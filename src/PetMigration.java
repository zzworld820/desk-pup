import java.awt.Component;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.swing.*;

final class PetMigration {
    static final int LIMIT=64*1024*1024;
    static boolean included(String name){
        return name.matches("life\\.properties|mail-key|(?:letters|mail-contacts|packs)/(?:[\\p{L}0-9_ .-]+/)*[\\p{L}0-9_ .-]+")&&!Arrays.asList(name.split("/")).contains("..");
    }
    static Cipher cipher(char[] password,byte[] salt,byte[] iv,int mode)throws GeneralSecurityException{
        var spec=new PBEKeySpec(password,salt,310000,256);
        try{
            var key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec);
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new SecretKeySpec(key.getEncoded(),"AES"),new GCMParameterSpec(128,iv));return cipher;
        }finally{spec.clearPassword();}
    }
    static void exportTo(Path home,Path dest,char[] password)throws Exception{
        var bytes=new ByteArrayOutputStream();long total=0;
        try(var zip=new ZipOutputStream(bytes);var paths=Files.walk(home)){
            for(Path file:paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).toList()){
                String name=home.relativize(file).toString().replace(File.separatorChar,'/');
                if(!included(name))continue;
                total+=Files.size(file);if(total>LIMIT)throw new IOException(I18n.t("迁移包超过 64 MB"));
                zip.putNextEntry(new ZipEntry(name));Files.copy(file,zip);zip.closeEntry();
            }
        }
        byte[] salt=new byte[16],iv=new byte[12];SecureRandom rng=new SecureRandom();rng.nextBytes(salt);rng.nextBytes(iv);
        byte[] data=cipher(password,salt,iv,Cipher.ENCRYPT_MODE).doFinal(bytes.toByteArray());
        try(var out=Files.newOutputStream(dest,StandardOpenOption.CREATE_NEW)){out.write(salt);out.write(iv);out.write(data);}
    }
    static void restore(Path home,Path src,char[] password)throws Exception{
        if(Files.size(src)>LIMIT+65536)throw new IOException(I18n.t("文件太大"));
        byte[] data=Files.readAllBytes(src);
        byte[] clear=cipher(password,Arrays.copyOfRange(data,0,16),Arrays.copyOfRange(data,16,28),Cipher.DECRYPT_MODE).doFinal(data,28,data.length-28);
        Map<String,byte[]> entries=new TreeMap<>();int remaining=LIMIT;
        try(var zip=new ZipInputStream(new ByteArrayInputStream(clear))){
            for(ZipEntry entry;(entry=zip.getNextEntry())!=null;){
                String name=entry.getName();if(!included(name)||entries.containsKey(name)||entries.size()>10000)throw new IOException(I18n.t("迁移包目录无效"));
                byte[] part=zip.readNBytes(remaining+1);remaining-=part.length;if(remaining<0)throw new IOException(I18n.t("迁移包过大"));entries.put(name,part);
            }
        }
        if(!entries.containsKey("life.properties")||!entries.containsKey("mail-key"))throw new IOException(I18n.t("缺少身份文件"));
        for(String name:entries.keySet()){
            Path path=home.resolve(name);
            if(Files.exists(path,LinkOption.NOFOLLOW_LINKS))throw new IOException(I18n.t("目标已有宠物资料"));
            for(Path parent=path.getParent();!parent.equals(home);parent=parent.getParent())if(Files.isSymbolicLink(parent))throw new IOException(I18n.t("目标目录无效"));
        }
        List<Path> created=new ArrayList<>();
        try{for(var entry:entries.entrySet()){
            Path file=home.resolve(entry.getKey());Files.createDirectories(file.getParent());
            Files.createFile(file);created.add(file);Files.write(file,entry.getValue());
        }}catch(IOException failure){for(Path path:created)Files.deleteIfExists(path);throw failure;}
    }
    static boolean choose(Component parent,boolean importing){
        JFileChooser files=new JFileChooser();
        if(!importing)files.setSelectedFile(new File(I18n.t("小狗迁移包.pupbackup")));
        if((importing?files.showOpenDialog(parent):files.showSaveDialog(parent))!=JFileChooser.APPROVE_OPTION)return false;
        char[] pass=Cabin.password(parent,importing?I18n.t("接回小狗"):I18n.t("导出迁移包"),
                importing?I18n.t("输入导出时设置的迁移密码"):I18n.t("设置迁移密码（至少 8 位），请单独保管"));
        if(pass==null)return false;
        try{
            if(pass.length<8)throw new IOException(I18n.t("迁移密码至少 8 位"));
            if(importing)restore(Pup.home,files.getSelectedFile().toPath(),pass);else exportTo(Pup.home,files.getSelectedFile().toPath(),pass);
            Cabin.notice(parent,importing?I18n.t("接回小狗"):I18n.t("导出迁移包"),importing?I18n.t("已恢复小狗。"):I18n.t("已导出，请单独保管迁移密码。"));return true;
        }catch(Exception e){
            Cabin.notice(parent,I18n.t("迁移失败"),pass.length<8?I18n.t("迁移密码至少 8 位。"):I18n.t("迁移失败，请检查密码、文件及目标位置。"));return false;
        }
        finally{Arrays.fill(pass,'\0');}
    }
}
