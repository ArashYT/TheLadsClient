package com.thelads.core.v1_21_1.render;

import com.thelads.core.perf.BuiltInRender;
import org.slf4j.LoggerFactory;

/** Lads Flerovium and Kerria remakes on 1.21.1 (Fabric, and Forge through Connector): built in, no setting; see BuiltInRender. */
public final class Render121 {
    private Render121() {}

    /** Client initializer: logs what runs this session (the mixins were already chosen by RenderMixinPlugin121). */
    public static void init() {
        String items = BuiltInRender.standDownReason(BuiltInRender.FLEROVIUM), animations = BuiltInRender.standDownReason(BuiltInRender.KERRIA);
        LoggerFactory.getLogger("TheLadsCore").info("Lads render: Flerovium item culling {}, Kerria texture animation {}",
            items == null ? "on" : "off (" + items + ")", animations == null ? "on" : "off (" + animations + ")");
        if (Boolean.getBoolean("thelads.verifyAutoWorld") || System.getProperty("thelads.qaScript") != null) RenderProbe121.register();
        String mmcss = com.thelads.core.perf.MmcssBoost.register(); // Windows MMCSS "Games" registration on the main thread
        if (mmcss != null) LoggerFactory.getLogger("TheLadsCore").info(mmcss);
    }
}
