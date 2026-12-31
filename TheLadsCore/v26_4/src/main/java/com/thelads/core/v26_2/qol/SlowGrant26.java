package com.thelads.core.v26_2.qol;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Big /advancement grant|revoke runs in a singleplayer / LAN world, spread over ticks. Vanilla does the whole list in one tick:
 * with a few hundred thousand advancements (Advancement Master) that closes the game. The chat lines and toasts still come, like
 * vanilla (owner 2026-12-31); -Dlads.slowgrant.quiet=true hides them and shows a progress line instead. Integrated server thread
 * only; nothing is sent that vanilla would not send.
 */
public final class SlowGrant26 {
    private static final Logger LOG = LoggerFactory.getLogger("Lads slow grant");
    /** Runs up to this size are left to vanilla. */
    private static final int THRESHOLD = Integer.getInteger("lads.slowgrant.threshold", 2000);
    private static final int MS_PER_TICK = Integer.getInteger("lads.slowgrant.ms", 25);
    private static final int MAX_PER_TICK = Integer.getInteger("lads.slowgrant.max", 1000);
    private static final int HUSH_TICKS = 5;
    private static final boolean QUIET = Boolean.getBoolean("lads.slowgrant.quiet");
    /** A reward function that holds the tick longer than this during a slow grant is cut off (0 = never). */
    private static final long FUNCTION_MAX_NS = Integer.getInteger("lads.slowgrant.functionMs", 3000) * 1_000_000L;
    private static long stepStart; // server thread; 0 outside step()
    private static boolean stepCut;

    /** Server thread, once per command of a running function. Seen on the recording server: a macro loop that ran for 60 s. */
    public static boolean overdue() {
        long start = stepStart;
        if (start == 0 || FUNCTION_MAX_NS <= 0 || System.nanoTime() - start < FUNCTION_MAX_NS) return false;
        if (!stepCut) {
            stepCut = true;
            LOG.warn("Slow grant: a reward function ran over {} ms and was cut off", FUNCTION_MAX_NS / 1_000_000L);
        }
        return true;
    }

    /** True only while tick() is granting or revoking: no chat announcements then. */
    public static boolean suppress;

    /** One queue per player, the head job is the running one. */
    private static final Map<UUID, ArrayDeque<Job>> jobs = new LinkedHashMap<>();
    /** Players whose advancement packets must not pop toasts -> ticks left (outlives the job so the last flush is covered). */
    private static final Map<UUID, Integer> hush = new HashMap<>();
    private static MinecraftServer owner;
    private static int ticks;

    private static final class Job {
        final UUID uuid;
        final String name;
        final CommandSourceStack source;
        final boolean grant;
        final Iterator<AdvancementHolder> left;
        final int total;
        final long start = System.nanoTime();
        int done, changed, errors, thisTick;

        Job(ServerPlayer player, CommandSourceStack source, boolean grant, List<AdvancementHolder> advancements) {
            uuid = player.getUUID();
            name = player.getScoreboardName();
            this.source = source;
            this.grant = grant;
            left = advancements.iterator();
            total = advancements.size();
        }
    }

    private static long lastTick; // end of the grant work in the last tick
    private static long lastRest; // what the server did between two grant slices, ns

    private SlowGrant26() {}

    public static boolean quiet(UUID uuid) {
        return hush.containsKey(uuid);
    }

    /** @return false if the run is small enough for vanilla to do it at once */
    public static boolean tryQueue(CommandSourceStack source, Collection<ServerPlayer> targets, boolean grant,
                                   Collection<AdvancementHolder> advancements) {
        if ((long) targets.size() * advancements.size() <= THRESHOLD) return false;
        List<AdvancementHolder> copy = List.copyOf(advancements);
        for (ServerPlayer player : targets) {
            ArrayDeque<Job> queue = jobs.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
            queue.removeIf(job -> job.grant != grant); // the opposite command stops what is still pending
            queue.add(new Job(player, source, grant, copy));
            if (QUIET) hush.put(player.getUUID(), HUSH_TICKS);
        }
        String text = (grant ? "Granting " : "Revoking ") + number(copy.size()) + " advancements "
            + (grant ? "to " : "from ") + targets.size() + (targets.size() == 1 ? " player" : " players") + " in the background.";
        if (QUIET) source.sendSuccess(() -> Component.literal(text), true);
        LOG.info(text);
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (owner != server) { // another world: nothing carries over
            owner = server;
            jobs.clear();
            hush.clear();
        }
        hush.values().removeIf(n -> n <= 1);
        hush.replaceAll((uuid, n) -> n - 1);
        if (jobs.isEmpty()) {
            lastTick = 0;
            lastRest = 0;
            return;
        }
        // A tick that already runs long (reward functions, the pack's own counters) would leave the grant a sliver of the time:
        // it gets as much as the rest of the last tick took, up to a quarter second.
        long budget = Math.max(1, MS_PER_TICK) * 1_000_000L;
        if (lastTick != 0) budget = Math.max(budget, Math.min(250_000_000L, lastRest));
        long began = System.nanoTime();
        if (lastTick != 0) lastRest = began - lastTick;
        long end = began + budget;
        int max = Math.max(1, MAX_PER_TICK);

        List<Job> active = new ArrayList<>();
        for (Iterator<ArrayDeque<Job>> it = jobs.values().iterator(); it.hasNext(); ) {
            ArrayDeque<Job> queue = it.next();
            Job job = queue.peek();
            if (server.getPlayerList().getPlayer(job.uuid) == null) {
                LOG.info("{} left, dropped {} pending advancements", job.name, pending(queue));
                it.remove();
                continue;
            }
            job.thisTick = 0;
            if (QUIET) hush.put(job.uuid, HUSH_TICKS);
            active.add(job);
        }

        suppress = QUIET;
        try {
            // A copy of the heads: a reward function may queue or cancel while we work.
            work:
            while (!active.isEmpty()) {
                for (Iterator<Job> it = active.iterator(); it.hasNext(); ) {
                    Job job = it.next();
                    ArrayDeque<Job> queue = jobs.get(job.uuid);
                    ServerPlayer player = server.getPlayerList().getPlayer(job.uuid);
                    if (queue == null || queue.peek() != job || player == null) {
                        it.remove();
                        continue;
                    }
                    long before = System.nanoTime();
                    stepStart = before;
                    stepCut = false;
                    try {
                        if (job.left.hasNext()) step(server, player, job);
                    } finally {
                        stepStart = 0;
                    }
                    long took = (System.nanoTime() - before) / 1_000_000L;
                    if (took >= 1000) LOG.info("One advancement took {} ms ({} of {})", took, number(job.done), number(job.total));
                    if (!job.left.hasNext()) {
                        it.remove();
                        finish(player, job);
                    } else if (++job.thisTick >= max) {
                        it.remove();
                    }
                    if (System.nanoTime() >= end) break work;
                }
            }
        } finally {
            suppress = false;
        }
        if (lastRest >= 3_000_000_000L) LOG.info("Server tick took {} ms outside the grant", lastRest / 1_000_000L);
        lastTick = System.nanoTime();

        if (!QUIET || ++ticks % 20 != 0) return;
        for (ArrayDeque<Job> queue : jobs.values()) {
            Job job = queue.peek();
            ServerPlayer player = server.getPlayerList().getPlayer(job.uuid);
            if (player != null) player.sendOverlayMessage(Component.literal("Advancements " + number(job.done) + " / " + number(job.total)));
        }
    }

    /** What vanilla's AdvancementCommands.Action GRANT / REVOKE does for one player and one advancement. */
    private static void step(MinecraftServer server, ServerPlayer player, Job job) {
        AdvancementHolder queued = job.left.next();
        job.done++;
        try {
            AdvancementHolder holder = server.getAdvancements().get(queued.id()); // a /reload may have replaced or removed it
            if (holder == null) return;
            PlayerAdvancements advancements = player.getAdvancements();
            AdvancementProgress progress = advancements.getOrStartProgress(holder);
            if (job.grant ? progress.isDone() : !progress.hasProgress()) return;
            for (String criterion : job.grant ? progress.getRemainingCriteria() : progress.getCompletedCriteria()) {
                if (job.grant) advancements.award(holder, criterion);
                else advancements.revoke(holder, criterion);
            }
            job.changed++;
        } catch (Throwable t) {
            if (++job.errors <= 10) LOG.warn("{} failed for {}", queued.id(), job.name, t);
        }
    }

    private static void finish(ServerPlayer player, Job job) {
        ArrayDeque<Job> queue = jobs.get(job.uuid);
        if (queue == null || queue.peek() != job) return; // cancelled by the last reward function
        queue.poll();
        if (queue.isEmpty()) jobs.remove(job.uuid);
        String text = (job.grant ? "Granted " : "Revoked ") + number(job.changed) + " advancements "
            + (job.grant ? "to " : "from ") + job.name + " in "
            + String.format(Locale.US, "%.1f", (System.nanoTime() - job.start) / 1e9) + " s"
            + (job.errors == 0 ? "" : " (" + job.errors + " failed, see the log)");
        if (!QUIET) { // the vanilla line
            job.source.sendSuccess(() -> Component.translatable(job.grant ? "commands.advancement.grant.many.to.one.success"
                : "commands.advancement.revoke.many.to.one.success", job.changed, player.getDisplayName()), true);
        } else if (job.source.getEntity() == player) player.sendSystemMessage(Component.literal(text));
        else job.source.sendSuccess(() -> Component.literal(text), true);
        LOG.info(text);
    }

    private static int pending(ArrayDeque<Job> queue) {
        int n = 0;
        for (Job job : queue) n += job.total - job.done;
        return n;
    }

    private static String number(int n) {
        return String.format(Locale.US, "%,d", n);
    }
}
