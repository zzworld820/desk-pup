import java.awt.Desktop;
import java.awt.datatransfer.*;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import javax.swing.*;

class FileMeal extends TransferHandler {
    final Pup p;
    FileMeal(Pup p){this.p=p;}
    public boolean canImport(TransferSupport s){return s.isDrop() && s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);}
    public boolean importData(TransferSupport s){
        if(!canImport(s))return false;
        try{
            List<?> files=(List<?>)s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            if(files.size()!=1||!(files.get(0) instanceof File f)||!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS)){p.say("一次只能吃一个普通文件。");return false;}
            long bytes=Files.size(f.toPath());
            boolean ok;
            if(Desktop.isDesktopSupported()&&Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH))ok=Desktop.getDesktop().moveToTrash(f);
            else if(System.getProperty("os.name").equals("Linux"))ok=new ProcessBuilder("gio","trash","--",f.getAbsolutePath()).start().waitFor()==0;
            else ok=false;
            if(!ok)throw new IllegalStateException();
            p.acceptFile(f.getName(),bytes);return true;
        }catch(Exception e){p.say("没能移入回收站，这顿没吃成。");return false;}
    }
}
