import java.awt.Desktop;
import java.awt.datatransfer.*;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

class FileMeal extends TransferHandler {
    final Pup p;
    private boolean checkingUpdate;
    FileMeal(Pup p){this.p=p;}
    public boolean canImport(TransferSupport s){return s.isDrop() && s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);}
    public boolean importData(TransferSupport s){
        if(!canImport(s))return false;
        try{
            List<?> files=(List<?>)s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            if(files.size()!=1||!(files.get(0) instanceof File f)||!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS)){p.say("一次只能吃一个普通文件。");return false;}
            String name=f.getName().toLowerCase(Locale.ROOT);
            if(name.endsWith(".pup")||isInstaller(name)){
                if((s.getSourceDropActions()&COPY)==0){
                    p.say("请以复制方式拖入，原包要留着。");
                    return false;
                }
                s.setDropAction(COPY);
                return handleUpdateDrop(f.toPath());
            }
            long bytes=Files.size(f.toPath());
            boolean ok;
            if(Desktop.isDesktopSupported()&&Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH))ok=Desktop.getDesktop().moveToTrash(f);
            else if(System.getProperty("os.name").equals("Linux"))ok=new ProcessBuilder("gio","trash","--",f.getAbsolutePath()).start().waitFor()==0;
            else ok=false;
            if(!ok)throw new IllegalStateException();
            p.acceptFile(f.getName(),bytes);return true;
        }catch(Exception e){p.say("没能移入回收站，这顿没吃成。");return false;}
    }

    private static boolean isInstaller(String name){
        return name.startsWith("deskpup-")
            && (name.endsWith(".exe")||name.endsWith(".deb")||name.endsWith(".dmg"));
    }

    boolean handleUpdateDrop(Path file){
        String name=file.getFileName().toString().toLowerCase(Locale.ROOT);
        if(isInstaller(name)){
            p.say("这是安装包，退出后再打开它吧。");
            return true;
        }
        if(!name.endsWith(".pup"))return false;
        PetNetwork network=p.services.network;
        if(network==null){
            p.say("更新目录暂时用不了。");
            return false;
        }
        if(checkingUpdate||p.upgrading){
            p.say("上一份更新还在处理呢。");
            return false;
        }

        checkingUpdate=true;
        p.say("让我看看这是什么新本领。");
        new SwingWorker<PetUpdates.Bundle,Void>(){
            @Override protected PetUpdates.Bundle doInBackground() throws Exception {
                var bundle=PetUpdates.readDropped(file);
                return network.updates.accept(bundle)?bundle:null;
            }

            @Override protected void done(){
                try{
                    var bundle=get();
                    if(bundle==null){
                        p.say("这份更新已经有了，或版本更旧。");
                    }else if(bundle.kind()==PetUpdates.Kind.STYLE){
                        p.refreshStyle();
                        p.say("换好新衣服啦！");
                    }else{
                        p.say("新本领收到！右键确认后我再重启。");
                    }
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    p.say("刚才没检查完，请再拖一次。");
                }catch(ExecutionException failure){
                    p.say("验包失败，请检查更新包和存档目录。");
                }finally{
                    checkingUpdate=false;
                }
            }
        }.execute();
        return true;
    }
}
