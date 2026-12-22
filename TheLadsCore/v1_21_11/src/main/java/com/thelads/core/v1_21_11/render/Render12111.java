package com.thelads.core.v1_21_11.render;

import com.thelads.core.perf.BuiltInRender;
import org.slf4j.LoggerFactory;

/** Lads Flerovium and Kerria remakes on 26.3: built in, no setting; see BuiltInRender. */
public final class Render12111 {
    private Render12111() {}

    /** Client initializer: logs what runs this session (the mixins were already chosen by RenderMixinPlugin12111). */
    public static void init() {
        String items = BuiltInRender.standDownReason(BuiltInRender.FLEROVIUM), animations = BuiltInRender.standDownReason(BuiltInRender.KERRIA);
        LoggerFactory.getLogger("TheLadsCore").info("Lads render: Flerovium item culling {}, Kerria texture animation {}",
            items == null ? "on" : "off (" + items + ")", animations == null ? "on" : "off (" + animations + ")");
        if (Boolean.getBoolean("thelads.verifyAutoWorld"))
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(RenderProbe12111::tick);
        String mmcss = com.thelads.core.perf.MmcssBoost.register(); // Windows MMCSS "Games" registration on the main thread
        if (mmcss != null) LoggerFactory.getLogger("TheLadsCore").info(mmcss);
    }
}
