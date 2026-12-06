import java.awt.Desktop;
import java.awt.datatransfer.*;
import java.io.File;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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
            if(files.size()!=1||!(files.get(0) instanceof File f)){
                p.say("一次只能喂一个文件或文件夹。");
                return false;
            }
            Path path=f.toPath();
            var attributes=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!attributes.isRegularFile()&&!attributes.isDirectory()){
                p.say("请拖入普通文件或文件夹。");
                return false;
            }
            String name=f.getName().toLowerCase(Locale.ROOT);
            if(attributes.isRegularFile()&&(name.endsWith(".pup")||isInstaller(name))){
                if((s.getSourceDropActions()&COPY)==0){
                    p.say("请以复制方式拖入，原包要留着。");
                    return false;
                }
                s.setDropAction(COPY);
                return handleUpdateDrop(path);
            }
            return serveMeal(path,attributes);
        }catch(Exception e){p.say("没能移入回收站，这顿没吃成。");return false;}
    }

    private boolean serveMeal(Path path,BasicFileAttributes attributes){
        try{
            if(moveToTrash(path.toFile())){
                if(attributes.isDirectory())p.acceptFolder();
                else p.acceptFile(path.getFileName().toString(),attributes.size());
                return true;
            }
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
        }catch(java.io.IOException|RuntimeException failure){
            System.err.println(failure);
        }
        p.say("没能移入回收站，这顿没吃成。");
        return false;
    }

    boolean moveToTrash(File file) throws java.io.IOException,InterruptedException{
        if(Desktop.isDesktopSupported()&&Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH))
            return Desktop.getDesktop().moveToTrash(file);
        return System.getProperty("os.name").equals("Linux")
            && new ProcessBuilder("gio","trash","--",file.getAbsolutePath()).start().waitFor()==0;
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
        record CheckedUpdate(PetUpdates.Bundle bundle,BasicFileAttributes source,boolean accepted) {}
        new SwingWorker<CheckedUpdate,Void>(){
            @Override protected CheckedUpdate doInBackground() throws Exception {
                var source=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if(!source.isRegularFile())throw new java.io.IOException("更新包必须是普通文件");
                var bundle=PetUpdates.readDropped(file);
                return new CheckedUpdate(bundle,source,network.updates.accept(bundle));
            }

            @Override protected void done(){
                try{
                    var checked=get();
                    var bundle=checked.bundle();
                    if(!checked.accepted()){
                        handleKnownUpdate(file,bundle,checked.source(),network.updates);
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

    private void handleKnownUpdate(Path file,PetUpdates.Bundle bundle,BasicFileAttributes source,PetUpdates updates){
        var kind=bundle.kind();
        int applied=kind==PetUpdates.Kind.APP?updates.active:p.appliedStyleVersion;
        int latest=updates.version(kind);
        if(bundle.version()!=latest){
            p.say("这份更新版本更旧，原包留着。");
        }else if(bundle.version()!=applied || p.upgrading){
            p.say(kind==PetUpdates.Kind.APP?"这份更新已暂存，右键确认后再重启。":"这份衣服还没穿上，原包留着。");
        }else{
            try{
                Path realFile=file.toRealPath();
                Path bundledRelease=PetUpdates.launcher().toRealPath().resolveSibling("release.pup");
                if(realFile.startsWith(updates.dir.toRealPath()) || realFile.equals(bundledRelease)){
                    p.say("这是程序自己的更新包，留着备用。");
                    return;
                }
                var current=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if(!current.isRegularFile() || !Objects.equals(source.fileKey(),current.fileKey())
                    || source.size()!=current.size() || !source.lastModifiedTime().equals(current.lastModifiedTime())){
                    p.say("更新包刚才有变动，请再拖一次。");
                    return;
                }
                serveMeal(file,current);
            }catch(Exception failure){
                p.say("没能移入回收站，这顿没吃成。");
            }
        }
    }
}
