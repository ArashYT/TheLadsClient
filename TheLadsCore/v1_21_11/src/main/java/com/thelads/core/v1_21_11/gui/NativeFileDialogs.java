package com.thelads.core.v1_21_11.gui;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
/** TinyFD uses Windows Explorer dialogs on Windows. No render-thread blocking. */
public final class NativeFileDialogs {
    private static final AtomicBoolean OPEN=new AtomicBoolean();
    private NativeFileDialogs(){}
    public static CompletableFuture<Path> choose(boolean folder){return choose(folder,folder?"Add world save folder":"Add skin PNG");}
    /** The game's own dialog (tinyfd, as on 1.20.1), which FileDialogs opens off Windows (VanillaGameBridge12111.gameFileDialog); blocks its own thread only. */
    public static CompletableFuture<Path> choose(boolean folder,String title,String filterName,String... extensions){
        if(!OPEN.compareAndSet(false,true))return CompletableFuture.failedFuture(new IllegalStateException("A file dialog is already open"));
        var result=new CompletableFuture<Path>();
        Thread thread=new Thread(()->{
            try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
                org.lwjgl.PointerBuffer patterns=null;
                if(extensions.length>0){
                    patterns=stack.mallocPointer(extensions.length);
                    for(String extension:extensions)patterns.put(stack.UTF8("*."+extension));
                    patterns.flip();
                }
                String picked=folder?TinyFileDialogs.tinyfd_selectFolderDialog(title,"") // LWJGL refuses a null default path
                    :TinyFileDialogs.tinyfd_openFileDialog(title,(CharSequence)null,patterns,extensions.length>0?filterName:null,false);
                result.complete(picked==null?null:Path.of(picked));
            }catch(Throwable failure){result.completeExceptionally(failure);}
            finally{OPEN.set(false);}
        },"Lads file dialog");
        thread.setDaemon(true);
        thread.start();
        return result;
    }
    public static CompletableFuture<Path> choose(boolean folder,String title){
        if(!OPEN.compareAndSet(false,true))return CompletableFuture.failedFuture(new IllegalStateException("A file dialog is already open"));
        return CompletableFuture.supplyAsync(()->{
            try{
                String selected=folder?TinyFileDialogs.tinyfd_selectFolderDialog(title,null)
                    :TinyFileDialogs.tinyfd_openFileDialog(title,null,(org.lwjgl.PointerBuffer)null,"PNG skin",false);
                return selected==null?null:Path.of(selected);
            }finally{OPEN.set(false);}
        });
    }
}
