using System;
using System.Buffers.Binary;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using CmlLib.Core.ProcessBuilder;

namespace TheLadsLauncher.Services;

/// <summary>
/// Adds our own startup agent (TheLadsBoost: replays the transformed class bytes of the last start and preloads them)
/// to a game launch. Only the jar shipped with the launcher, checked against <see cref="JarSha256"/>, is ever added, and
/// only after <see cref="LaunchService.EnsureSecurityJvmArguments"/> refused every user-supplied agent. Turned off by the
/// StartupBoost setting, LADS_BOOST=0, or a file named "off" in the game's .lads-boost folder (read by the agent itself).
/// Per-jar invalidation and install-time cache seeding can be turned off via LADS_BOOST_PER_JAR=0 / LADS_BOOST_SEED=0.
/// </summary>
public static class StartupBoost
{
    /// <summary>SHA-256 of boost/lads-boost.jar. Update together with the jar (StartupBoostTests checks they match).</summary>
    public const string JarSha256 = "ABB0DBD063015F068BAC5AE70F91871A8BBB434C3941CFB03C1D0BECEA12657B";

    /// <summary>LBC5 index header magic written by BoostHooks.</summary>
    public const int CacheMagic = 0x4C424335;

    /// <summary>Fabric (Knot) and 1.8.9 Forge on RetroFuturaBootstrap: the two class loaders the agent knows how to patch.</summary>
    private static readonly HashSet<string> Versions = new(StringComparer.Ordinal) { "26.4.1", "26.4", "26.3", "1.21.11", "1.21.1", "1.20.1", "1.8.9" };

    private sealed record CachedHash(long Size, long Ticks, string Hash);
    private static readonly ConcurrentDictionary<string, CachedHash> JarHashMemo = new(StringComparer.OrdinalIgnoreCase);

    public static string JarPath => Path.Combine(AppContext.BaseDirectory, "boost", "lads-boost.jar");

    public static bool Supports(string? minecraftVersion) => minecraftVersion != null && Versions.Contains(minecraftVersion);

    public static bool Enabled(LauncherSettings settings) =>
        settings.StartupBoost && Environment.GetEnvironmentVariable("LADS_BOOST") != "0";

    /// <summary>Kill switch for per-jar invalidation and seed merging: LADS_BOOST_PER_JAR=0 reverts to legacy monolithic keying.</summary>
    public static bool PerJarEnabled() => Environment.GetEnvironmentVariable("LADS_BOOST_PER_JAR") != "0";

    /// <summary>Kill switch for install-time seeding and seedDir fallback: LADS_BOOST_SEED=0 (or LADS_BOOST_PER_JAR=0).</summary>
    public static bool SeedingEnabled() => PerJarEnabled() && Environment.GetEnvironmentVariable("LADS_BOOST_SEED") != "0";

    /// <summary>Bundled seed cache folder shipped alongside the launcher for a given Minecraft version, if any.</summary>
    public static string? BundledSeedDirectory(string? bundleRoot, string? minecraftVersion) =>
        string.IsNullOrEmpty(bundleRoot) || string.IsNullOrEmpty(minecraftVersion)
            ? null
            : Path.Combine(bundleRoot, "boost", "seed", minecraftVersion);

    /// <summary>Per-machine shared seed cache folder populated from clean exits for a given Minecraft version or isolated pack seed key.</summary>
    public static string? SharedSeedDirectory(string? baseDirectory, string? seedKey) =>
        string.IsNullOrEmpty(baseDirectory) || string.IsNullOrEmpty(seedKey)
            ? null
            : Path.Combine(baseDirectory, "boost-seeds", seedKey);

    /// <summary>Returns the first valid LBC5 seed directory (pack-specific shared seed if distinct, then bundled, then version shared seed), or null if none.</summary>
    public static string? ResolveSeedDirectory(string? bundleRoot, string? baseDirectory, string? minecraftVersion, string? seedKey = null)
    {
        if (!SeedingEnabled() || !Supports(minecraftVersion)) return null;
        if (!string.IsNullOrEmpty(seedKey) && !string.Equals(seedKey, minecraftVersion, StringComparison.OrdinalIgnoreCase))
        {
            var packShared = SharedSeedDirectory(baseDirectory, seedKey);
            if (packShared != null && IsValidCacheDir(packShared, out _, out _)) return packShared;
        }
        var bundled = BundledSeedDirectory(bundleRoot, minecraftVersion);
        if (bundled != null && IsValidCacheDir(bundled, out _, out _)) return bundled;
        var shared = SharedSeedDirectory(baseDirectory, minecraftVersion);
        if (shared != null && IsValidCacheDir(shared, out _, out _)) return shared;
        return null;
    }

    /// <summary>
    /// Validates that <paramref name="dir"/> holds a clean, readable LBC5 cache (no pending crash guard, valid magic,
    /// referenced cache-*.dat exists with exact expected length).
    /// </summary>
    public static bool IsValidCacheDir(string? dir, out string? dataFile, out long dataLen)
    {
        dataFile = null;
        dataLen = 0;
        if (string.IsNullOrEmpty(dir) || !Directory.Exists(dir)) return false;
        if (File.Exists(Path.Combine(dir, "pending"))) return false;
        var idxPath = Path.Combine(dir, "cache.idx");
        if (!File.Exists(idxPath)) return false;
        try
        {
            using var fs = File.OpenRead(idxPath);
            // Header: int32 magic (4) + byte[32] envKey + byte perJar (1) + byte[32] legacyKey + uint16 utfLen (2) + ...
            if (fs.Length < 4 + 32 + 1 + 32 + 2 + 8 + 4) return false;
            Span<byte> hdr = stackalloc byte[4 + 32 + 1 + 32 + 2];
            fs.ReadExactly(hdr);
            int magic = BinaryPrimitives.ReadInt32BigEndian(hdr[..4]);
            if (magic != CacheMagic) return false;
            byte perJarFlag = hdr[36];
            if (perJarFlag != 1) return false;
            int utfLen = BinaryPrimitives.ReadUInt16BigEndian(hdr[(4 + 32 + 1 + 32)..]);
            if (utfLen <= 0 || utfLen > 256 || fs.Length < fs.Position + utfLen + 8) return false;
            byte[] nameBytes = new byte[utfLen];
            fs.ReadExactly(nameBytes);
            string file = Encoding.UTF8.GetString(nameBytes);
            if (!file.StartsWith("cache-", StringComparison.Ordinal) || file.Contains('/') || file.Contains('\\') || file.Contains(".."))
                return false;
            Span<byte> lenBuf = stackalloc byte[8];
            fs.ReadExactly(lenBuf);
            long expectedLen = BinaryPrimitives.ReadInt64BigEndian(lenBuf);
            if (expectedLen <= 0) return false;
            var datPath = Path.Combine(dir, file);
            var datInfo = new FileInfo(datPath);
            if (!datInfo.Exists || datInfo.Length != expectedLen) return false;
            dataFile = file;
            dataLen = expectedLen;
            return true;
        }
        catch (IOException) { return false; }
        catch (UnauthorizedAccessException) { return false; }
    }

    /// <summary>
    /// Seeds <c>&lt;gameDirectory&gt;/.lads-boost</c> at install/update time from a bundled or shared LBC5 seed when
    /// no valid local cache exists yet. Never overwrites a healthy local cache and never leaves a <c>pending</c> guard.
    /// Returns true if a seed was copied into place.
    /// </summary>
    public static bool SeedCache(string? bundleRoot, string? baseDirectory, string? gameDirectory,
        string? minecraftVersion, LauncherSettings settings, Action<string>? log = null, string? seedKey = null)
    {
        if (!Enabled(settings) || !SeedingEnabled() || !Supports(minecraftVersion) || string.IsNullOrEmpty(gameDirectory))
            return false;
        var targetDir = Path.Combine(gameDirectory, ".lads-boost");
        if (File.Exists(Path.Combine(targetDir, "off"))) return false;
        if (File.Exists(Path.Combine(targetDir, "pending"))) return false; // let the agent's crash guard clear it once
        if (IsValidCacheDir(targetDir, out _, out _)) return false;

        var seedDir = ResolveSeedDirectory(bundleRoot, baseDirectory, minecraftVersion, seedKey);
        if (seedDir == null || !IsValidCacheDir(seedDir, out var dataFile, out _) || dataFile == null)
            return false;
        if (string.Equals(Path.GetFullPath(seedDir), Path.GetFullPath(targetDir), StringComparison.OrdinalIgnoreCase))
            return false;

        try
        {
            CopyCacheFilesAtomically(seedDir, targetDir, dataFile);
            log?.Invoke($"[Launcher] Seeded startup boost cache for {minecraftVersion} from {seedDir}");
            return true;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            log?.Invoke($"[Launcher] Startup boost seed skipped: {ex.Message}");
            return false;
        }
    }

    /// <summary>
    /// After a clean game exit, promotes a healthy local LBC5 cache to <c>&lt;baseDirectory&gt;/boost-seeds/&lt;mcVer&gt;</c>
    /// so subsequent fresh profiles or post-update launches start warm.
    /// </summary>
    public static bool PromoteToSharedSeed(string? baseDirectory, string? gameDirectory,
        string? minecraftVersion, LauncherSettings settings, Action<string>? log = null, string? seedKey = null)
    {
        if (!Enabled(settings) || !SeedingEnabled() || !Supports(minecraftVersion)
            || string.IsNullOrEmpty(baseDirectory) || string.IsNullOrEmpty(gameDirectory))
            return false;
        var srcDir = Path.Combine(gameDirectory, ".lads-boost");
        if (!IsValidCacheDir(srcDir, out var dataFile, out _) || dataFile == null) return false;
        var effectiveKey = string.IsNullOrWhiteSpace(seedKey) ? minecraftVersion : seedKey;
        var dstDir = SharedSeedDirectory(baseDirectory, effectiveKey);
        if (string.IsNullOrEmpty(dstDir)) return false;
        if (string.Equals(Path.GetFullPath(srcDir), Path.GetFullPath(dstDir), StringComparison.OrdinalIgnoreCase))
            return false;

        try
        {
            var srcIdx = new FileInfo(Path.Combine(srcDir, "cache.idx"));
            var dstIdx = new FileInfo(Path.Combine(dstDir, "cache.idx"));
            if (dstIdx.Exists && IsValidCacheDir(dstDir, out _, out _)
                && dstIdx.LastWriteTimeUtc >= srcIdx.LastWriteTimeUtc)
            {
                return false;
            }
            CopyCacheFilesAtomically(srcDir, dstDir, dataFile);
            // Sweep older cache-*.dat files in the shared seed dir so it does not grow unboundedly
            foreach (var oldDat in Directory.EnumerateFiles(dstDir, "cache-*.dat"))
            {
                if (!string.Equals(Path.GetFileName(oldDat), dataFile, StringComparison.OrdinalIgnoreCase))
                    try { File.Delete(oldDat); } catch { }
            }
            log?.Invoke($"[Launcher] Updated shared startup boost seed for {minecraftVersion}");
            return true;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            log?.Invoke($"[Launcher] Could not update shared startup boost seed: {ex.Message}");
            return false;
        }
    }

    private static void CopyCacheFilesAtomically(string srcDir, string dstDir, string dataFile)
    {
        Directory.CreateDirectory(dstDir);
        string srcDat = Path.Combine(srcDir, dataFile);
        string dstDat = Path.Combine(dstDir, dataFile);
        if (!File.Exists(dstDat))
        {
            string tmpDat = dstDat + ".tmp";
            File.Copy(srcDat, tmpDat, overwrite: true);
            File.Move(tmpDat, dstDat, overwrite: true);
        }
        string srcOrder = Path.Combine(srcDir, "order.txt");
        if (File.Exists(srcOrder))
        {
            string dstOrder = Path.Combine(dstDir, "order.txt");
            string tmpOrder = dstOrder + ".tmp";
            File.Copy(srcOrder, tmpOrder, overwrite: true);
            File.Move(tmpOrder, dstOrder, overwrite: true);
        }
        string srcIdx = Path.Combine(srcDir, "cache.idx");
        string dstIdx = Path.Combine(dstDir, "cache.idx");
        string tmpIdx = dstIdx + ".tmp";
        File.Copy(srcIdx, tmpIdx, overwrite: true);
        File.Move(tmpIdx, dstIdx, overwrite: true);
    }

    /// <summary>Returns the arguments to append, or none (with the reason in <paramref name="skipped"/>).</summary>
    public static string[] Arguments(LauncherSettings settings, string? gameDirectory, string? minecraftVersion, string jarPath, out string? skipped)
        => Arguments(settings, gameDirectory, minecraftVersion, jarPath, seedDir: null, out skipped);

    /// <summary>Returns the arguments to append (including optional per-jar kill switch and seedDir), or none.</summary>
    public static string[] Arguments(LauncherSettings settings, string? gameDirectory, string? minecraftVersion,
        string jarPath, string? seedDir, out string? skipped)
    {
        skipped = null;
        if (!Enabled(settings)) { skipped = "off in settings"; return Array.Empty<string>(); }
        if (!Supports(minecraftVersion)) { skipped = "not used for " + minecraftVersion; return Array.Empty<string>(); }
        if (string.IsNullOrEmpty(gameDirectory)) { skipped = "no game directory"; return Array.Empty<string>(); }
        string? hash = Sha256(jarPath, gameDirectory);
        if (!string.Equals(hash, JarSha256, StringComparison.OrdinalIgnoreCase))
        {
            skipped = hash == null ? "agent jar missing" : "agent jar does not match its known hash";
            return Array.Empty<string>();
        }
        var args = new List<string>(5)
        {
            "-javaagent:" + jarPath,
            "-Dlads.boost.dir=" + Path.Combine(gameDirectory, ".lads-boost"),
            "-Dlads.boost.gameDir=" + gameDirectory,
        };
        if (!PerJarEnabled())
        {
            args.Add("-Dlads.boost.perJar=false");
        }
        else if (SeedingEnabled() && !string.IsNullOrEmpty(seedDir) && IsValidCacheDir(seedDir, out _, out _))
        {
            args.Add("-Dlads.boost.seedDir=" + seedDir);
        }
        return args.ToArray();
    }

    /// <summary>Call right after <see cref="LaunchService.EnsureSecurityJvmArguments"/>.</summary>
    public static void Apply(MLaunchOption options, LauncherSettings settings, string? gameDirectory,
        string? minecraftVersion, Action<string>? log = null, string? bundleRoot = null, string? baseDirectory = null, string? seedKey = null)
    {
        string[] args;
        string? skipped;
        try
        {
            string? seedDir = ResolveSeedDirectory(bundleRoot ?? AppContext.BaseDirectory, baseDirectory, minecraftVersion, seedKey);
            args = Arguments(settings, gameDirectory, minecraftVersion, JarPath, seedDir, out skipped);
        }
        catch (Exception ex) { args = Array.Empty<string>(); skipped = ex.Message; }
        if (args.Length == 0)
        {
            if (Supports(minecraftVersion)) log?.Invoke("[Launcher] Startup boost skipped: " + skipped);
            return;
        }
        var list = new List<MArgument>(options.ExtraJvmArguments ?? Array.Empty<MArgument>());
        foreach (var a in args) list.Add(new MArgument(a)); // one value each: paths may hold spaces
        options.ExtraJvmArguments = list.ToArray();
        log?.Invoke("[Launcher] Startup boost on");
    }

    private static string? Sha256(string path, string? gameDirectory)
    {
        try
        {
            var info = new FileInfo(path);
            if (!info.Exists) return null;
            string full = Path.GetFullPath(path);
            long size = info.Length;
            long ticks = info.LastWriteTimeUtc.Ticks;
            if (JarHashMemo.TryGetValue(full, out var memo) && memo.Size == size && memo.Ticks == ticks)
                return memo.Hash;
            if (!string.IsNullOrEmpty(gameDirectory) && Directory.Exists(gameDirectory))
            {
                if (FileHashCache.Get(gameDirectory, "sha256", info) is { } cached)
                {
                    JarHashMemo[full] = new CachedHash(size, ticks, cached);
                    return cached;
                }
            }
            using var s = File.OpenRead(path);
            string hash = Convert.ToHexString(SHA256.HashData(s));
            JarHashMemo[full] = new CachedHash(size, ticks, hash);
            if (!string.IsNullOrEmpty(gameDirectory) && Directory.Exists(gameDirectory))
            {
                FileHashCache.Put(gameDirectory, "sha256", info, hash);
                FileHashCache.Save(gameDirectory);
            }
            return hash;
        }
        catch (IOException) { return null; }
        catch (UnauthorizedAccessException) { return null; }
    }
}
