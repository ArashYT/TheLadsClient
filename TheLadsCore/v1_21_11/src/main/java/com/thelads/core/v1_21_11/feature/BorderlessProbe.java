package com.thelads.core.v1_21_11.feature;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Opt-in QA through the actual native window, not a simulated window model. */
public final class BorderlessProbe {
    public static int run() throws Exception {
        var window=Minecraft.getInstance().getWindow();
        // 1.21.11: GLFW, and Window has only the fullscreen flag (no exclusive/borderless fields): the borderless state is read off the
        // native window. toggleFullScreen only flips the flag, so setMode (where the module's mixin sits) is run right after it.
        var setMode=MemberQa12111.method(window.getClass(),"method_4479","()V");
        var module=NativeQualityOfLife.module("BorderlessFullscreen");boolean oldEnabled=module.isEnabled();
        boolean oldFull=window.isFullscreen();
        int width=window.getScreenWidth(),height=window.getScreenHeight(),passed=0;
        try{
            module.setEnabled(true);
            fullscreen(window,setMode,false);
            width=window.getScreenWidth();height=window.getScreenHeight();
            for(int i=0;i<2;i++){
                fullscreen(window,setMode,true);
                long handle=window.handle();
                long owner=GLFW.glfwGetWindowMonitor(handle);
                boolean decorated=GLFW.glfwGetWindowAttrib(handle,GLFW.GLFW_DECORATED)==GLFW.GLFW_TRUE;
                var monitor=window.findBestMonitor();
                require(monitor!=null,"monitor bounds available");
                var mode=GLFW.glfwGetVideoMode(monitor.getMonitor());
                require(mode!=null,"monitor bounds available");
                int[] x={0},y={0},w={0},h={0},mx={0},my={0};
                GLFW.glfwGetWindowPos(handle,x,y);GLFW.glfwGetWindowSize(handle,w,h);GLFW.glfwGetMonitorPos(monitor.getMonitor(),mx,my);
                org.slf4j.LoggerFactory.getLogger("TheLadsCore").info("Lads borderless window: GLFW window monitor={}, decorated={}, window rect x={} y={} w={} h={}, monitor rect x={} y={} w={} h={}, framebuffer {}x{}",
                    owner,decorated,x[0],y[0],w[0],h[0],mx[0],my[0],mode.width(),mode.height(),window.getWidth(),window.getHeight());
                require(window.isFullscreen(),"native borderless window path is active");passed++;
                require(owner==0,"borderless is a desktop window, not monitor fullscreen");passed++;
                require(!decorated,"native window has no decorations");passed++;
                // The capture-safe pad: EXTRA_HEIGHT past the display, as the mixin covers it.
                require(x[0]==mx[0]&&y[0]==my[0]&&w[0]==mode.width()&&h[0]==mode.height()+com.thelads.core.client.BorderlessWindow.EXTRA_HEIGHT,
                    "borderless covers the display plus the capture-safe pad");passed++;
                fullscreen(window,setMode,false);
                require(GLFW.glfwGetWindowAttrib(handle,GLFW.GLFW_DECORATED)==GLFW.GLFW_TRUE,"leaving fullscreen clears borderless state");passed++;
                require(window.getScreenWidth()==width&&window.getScreenHeight()==height,"windowed dimensions are restored");passed++;
            }
            org.slf4j.LoggerFactory.getLogger("TheLadsCore").info("Lads borderless probe END: {} passed, 0 failed",passed);
            return passed;
        }finally{module.setEnabled(oldEnabled);fullscreen(window,setMode,oldFull);}
    }
    private static void fullscreen(com.mojang.blaze3d.platform.Window window,java.lang.reflect.Method setMode,boolean on) throws ReflectiveOperationException {
        if(window.isFullscreen()!=on){window.toggleFullScreen();setMode.invoke(window);}
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}
