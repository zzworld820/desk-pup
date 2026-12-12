import java.awt.Desktop;
import java.awt.datatransfer.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

class FileMeal extends TransferHandler {
    final Pup p;
    private boolean checkingUpdate;
    private boolean servingBatch;
    FileMeal(Pup p){this.p=p;}
    boolean busy(){return checkingUpdate||servingBatch;}
    public boolean canImport(TransferSupport s){boolean ok=s.isDrop()&&s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        if(ok&&!p.data.containsKey("feedingNotice"))p.say(I18n.t("喂食会把文件或整个文件夹移到回收站"));
        return ok;}
    public boolean importData(TransferSupport s){
        if(!canImport(s))return false;
        try{
            List<?> files=(List<?>)s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            if(servingBatch){
                p.say(I18n.t("上一锅还在准备呢。"));
                return false;
            }
            if(files.size()>1){
                if((s.getSourceDropActions()&COPY)==0){
                    p.say(I18n.t("请以复制方式拖入，让我逐个处理。"));
                    return false;
                }
                s.setDropAction(COPY);
                return handleBatchDrop(files);
            }
            if(files.isEmpty()||!(files.get(0) instanceof File f))return false;
            Path path=f.toPath();
            var attributes=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!attributes.isRegularFile()&&!attributes.isDirectory()){
                p.say(I18n.t("请拖入普通文件或文件夹。"));
                return false;
            }
            if(attributes.isRegularFile()&&isUpdateFile(path)){
                if((s.getSourceDropActions()&COPY)==0){
                    p.say(I18n.t("请以复制方式拖入，原包要留着。"));
                    return false;
                }
                s.setDropAction(COPY);
                return handleUpdateDrop(path);
            }
            if(attributes.isRegularFile()&&PetdexArt.isOfflinePetZip(path)){
                if((s.getSourceDropActions()&COPY)==0){
                    p.say(I18n.t("请以复制方式拖入，原包要留着。"));
                    return false;
                }
                s.setDropAction(COPY);
                return handlePetPackDrop(path);
            }
            return serveMeal(path,attributes);
        }catch(Exception e){p.say(I18n.t("没能移入回收站，这顿没吃成。"));return false;}
    }

    private boolean confirmMeal(){
        if(p.data.containsKey("feedingNotice"))return true;
        if(!Cabin.confirm(p.frame,I18n.t("首次喂食"),I18n.t("喂食会将所选普通文件或整个文件夹移入系统回收站。继续喂食？")))return false;
        p.data.setProperty("feedingNotice","seen");p.save();return true;
    }
    boolean handleBatchDrop(List<?> files){
        var paths=new LinkedHashSet<Path>();
        for(Object item:files){
            if(item instanceof File file)paths.add(file.toPath().toAbsolutePath().normalize());
        }
        if(paths.isEmpty()||!confirmMeal())return false;
        servingBatch=true;
        p.say(I18n.t("我来煮一锅大杂烩！"));
        record BatchMeal(int moved,int folders,double bytes,int variety,int updateFiles) {}
        new SwingWorker<BatchMeal,Void>(){
            @Override protected BatchMeal doInBackground(){
                int moved=0, folders=0, updateFiles=0;
                double bytes=0;
                var categories=new HashSet<String>();
                for(Path path:paths){
                    try{
                        var attributes=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                        if(attributes.isRegularFile()&&isUpdateFile(path)){
                            updateFiles++;
                            continue;
                        }
                        if(!attributes.isRegularFile()&&!attributes.isDirectory())continue;
                        if(!moveToTrash(path.toFile()))continue;
                        moved++;
                        if(attributes.isDirectory()){
                            folders++;
                            categories.add(Cuisine.FOLDER.category());
                        }else{
                            bytes+=attributes.size();
                            categories.add(Cuisine.from(path.getFileName().toString()).category());
                        }
                    }catch(InterruptedException interrupted){
                        Thread.currentThread().interrupt();
                        break;
                    }catch(IOException|RuntimeException failure){
                        System.err.println(failure);
                    }
                }
                return new BatchMeal(moved,folders,bytes,categories.size(),updateFiles);
            }
            @Override protected void done(){
                try{
                    var batch=get();
                    int left=paths.size()-batch.moved();
                    String updateHint=batch.updateFiles()>0?I18n.t(" 更新包请单独拖入。"):"";
                    if(batch.moved()==0){
                        p.say(I18n.t("没有项目移入回收站。")+updateHint);
                        return;
                    }
                    p.acceptBatchMeal(batch.moved()-batch.folders(),batch.folders(),batch.bytes(),batch.variety());
                    if(left>0)p.say(p.speech+I18n.t(" 有 ")+left+I18n.t(" 项未移入回收站。")+updateHint);
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                }catch(ExecutionException failure){
                    p.say(I18n.t("这锅大杂烩没处理完。"));
                }finally{
                    servingBatch=false;
                }
            }
        }.execute();
        return true;
    }

    private boolean handlePetPackDrop(Path path){
        p.say(I18n.t("正在拆开新伙伴包裹…"));
        new SwingWorker<java.util.Properties,Void>(){
            @Override protected java.util.Properties doInBackground() throws Exception {
                java.util.Properties base=p.packs.isEmpty()?p.pack:p.packs.get(0);
                return PetdexArt.importOfflineZip(path,base);
            }
            @Override protected void done(){
                try{
                    java.util.Properties imported=get();
                    String id=imported.getProperty("id","");
                    String name=imported.getProperty("name",id);
                    p.packs.removeIf(k->id.equals(k.getProperty("id")));
                    p.packs.add(imported);
                    p.act(Action.GREET,I18n.tf("欢迎新伙伴「%s」入住！",name),5);
                    if(Cabin.confirm(p.frame,I18n.t("离线宠物导入成功"),
                            I18n.tf("已成功导入「%s」！现在打开「我的宠物」去领养或换班吗？",name))){
                        p.openRoster();
                    }
                }catch(Exception err){
                    Throwable cause=err instanceof ExecutionException && err.getCause()!=null?err.getCause():err;
                    p.say(I18n.t("导入宠物包失败：")+cause.getMessage());
                }
            }
        }.execute();
        return true;
    }

    private static boolean isUpdateFile(Path path){
        String name=path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".pup")||isInstaller(name);
    }

    private boolean serveMeal(Path path,BasicFileAttributes attributes){
        if(!confirmMeal())return false;
        try{
            if(moveToTrash(path.toFile())){
                if(attributes.isDirectory())p.acceptFolder();
                else p.acceptFile(path.getFileName().toString(),attributes.size());
                return true;
            }
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
        }catch(IOException|RuntimeException failure){
            System.err.println(failure);
        }
        p.say(I18n.t("没能移入回收站，这顿没吃成。"));
        return false;
    }

    boolean moveToTrash(File file) throws IOException,InterruptedException{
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
            p.say(I18n.t("这是安装包，退出后再打开它吧。"));
            return true;
        }
        if(!name.endsWith(".pup"))return false;
        PetNetwork network=p.services.network;
        if(network==null){
            p.say(I18n.t("更新目录暂时用不了。"));
            return false;
        }
        if(checkingUpdate||p.upgrading){
            p.say(I18n.t("上一份更新还在处理呢。"));
            return false;
        }

        checkingUpdate=true;
        p.say(I18n.t("让我看看这是什么新本领。"));
        record CheckedUpdate(PetUpdates.Bundle bundle,BasicFileAttributes source,boolean accepted) {}
        new SwingWorker<CheckedUpdate,Void>(){
            @Override protected CheckedUpdate doInBackground() throws Exception {
                var source=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if(!source.isRegularFile())throw new IOException(I18n.t("更新包必须是普通文件"));
                var bundle=PetUpdates.readDropped(file);
                return new CheckedUpdate(bundle,source,network.updates.accept(bundle));
            }

            @Override protected void done(){
                try{
                    var checked=get();
                    var bundle=checked.bundle();
                    if(checked.accepted())network.announce();
                    if(!checked.accepted()){
                        handleKnownUpdate(file,bundle,checked.source(),network.updates);
                    }else if(bundle.kind()==PetUpdates.Kind.STYLE){
                        p.refreshStyle();
                        p.say(I18n.t("换好新衣服啦！"));
                    }else{
                        p.say(I18n.t("新本领收到！右键确认后我再重启。"));
                    }
                }catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    p.say(I18n.t("刚才没检查完，请再拖一次。"));
                }catch(ExecutionException failure){
                    p.say(I18n.t("验包失败，请检查更新包和存档目录。"));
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
            p.say(I18n.t("这份更新版本更旧，原包留着。"));
        }else if(bundle.version()!=applied || p.upgrading){
            p.say(kind==PetUpdates.Kind.APP?I18n.t("这份更新已暂存，右键确认后再重启。"):I18n.t("这份衣服还没穿上，原包留着。"));
        }else{
            try{
                Path realFile=file.toRealPath();
                Path bundledRelease=PetUpdates.launcher().toRealPath().resolveSibling("release.pup");
                if(realFile.startsWith(updates.dir.toRealPath()) || realFile.equals(bundledRelease)){
                    p.say(I18n.t("这是程序自己的更新包，留着备用。"));
                    return;
                }
                var current=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                if(!current.isRegularFile() || !Objects.equals(source.fileKey(),current.fileKey())
                    || source.size()!=current.size() || !source.lastModifiedTime().equals(current.lastModifiedTime())){
                    p.say(I18n.t("更新包刚才有变动，请再拖一次。"));
                    return;
                }
                serveMeal(file,current);
            }catch(Exception failure){
                p.say(I18n.t("没能移入回收站，这顿没吃成。"));
            }
        }
    }
}
