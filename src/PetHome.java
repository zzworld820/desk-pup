import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

final class PetHome {
    private static final String OS=System.getProperty("os.name");
    private static final String MANAGED="DeskPup";
    enum Result { READY, DEFAULT_ICON, DIRECTORY_ONLY }

    private final Path directory,icons;

    PetHome(Path data){
        Path root=data.toAbsolutePath().normalize();
        directory=root.resolve("小狗的家");
        icons=root.resolve("home-icons");
    }

    Path directory(){return directory;}
    boolean exists(){return Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS);}

    Result update(String nickname,FestivalTheme theme,boolean create)throws IOException,InterruptedException{
        if(create)Files.createDirectories(directory);
        if(!exists())throw new IOException(I18n.t("找不到小狗的家"));

        String label=shortcutName(nickname);
        Path icon=prepareIcon(theme);
        if(OS.startsWith("Windows")){
            Result result=nativeResult(windows(label,icon,create));
            if(icon!=null)try{applyWindowsFolderIcon(icon);}
            catch(IOException failure){reportIconFailure(failure);}
            return result;
        }

        Path desktop;
        try{desktop=Roaming.directory();}
        catch(InterruptedException interrupted){throw interrupted;}
        catch(Exception failure){throw new IOException(I18n.t("无法查找桌面目录"),failure);}
        try{
            if(!Files.readAttributes(desktop,java.nio.file.attribute.BasicFileAttributes.class).isDirectory())
                return Result.DIRECTORY_ONLY;
        }catch(NoSuchFileException missing){
            return Result.DIRECTORY_ONLY;
        }
        if(OS.startsWith("Mac"))return updateMac(desktop,label,icon,create);
        if(OS.equals("Linux")){
            Path link=desktopSymlink(desktop,directory,label,create);
            if(link==null)return Result.DIRECTORY_ONLY;
            if(icon!=null)try{
                if(decorateLinux(link,icon))return Result.READY;
            }catch(IOException failure){reportIconFailure(failure);}
            return Result.DEFAULT_ICON;
        }
        return Result.DIRECTORY_ONLY;
    }

    private Path prepareIcon(FestivalTheme theme){
        try{
            byte[] png=HomeIcon.png(theme);
            Files.createDirectories(icons);
            boolean windows=OS.startsWith("Windows");
            Path icon=icons.resolve(theme.homeIcon()+(windows?".ico":".png"));
            PetUpdates.replace(icon,windows?HomeIcon.ico(png):png);
            return icon;
        }catch(IOException failure){
            reportIconFailure(failure);
            return null;
        }
    }

    private static void reportIconFailure(IOException failure){
        System.err.println("小狗家的图标："+failure.getMessage());
    }

    private Result updateMac(Path desktop,String label,Path icon,boolean create)throws IOException,InterruptedException{
        Path link=desktopSymlink(desktop,directory,label,false);
        if(link==null){
            try{
                Result alias=macShortcut(desktop,label,icon,create,null);
                if(alias!=Result.DIRECTORY_ONLY || !create)return alias;
            }catch(IOException aliasFailure){
                System.err.println("小狗家的访达替身："+aliasFailure.getMessage());
                if(!create)return Result.DIRECTORY_ONLY;
            }
            link=desktopSymlink(desktop,directory,label,true);
        }
        if(icon!=null)try{return macShortcut(desktop,label,icon,false,link);}
        catch(IOException failure){reportIconFailure(failure);}
        return Result.DEFAULT_ICON;
    }

    private Result macShortcut(Path desktop,String label,Path icon,boolean create,Path link)
            throws IOException,InterruptedException{
        return macResult(new ProcessBuilder("/usr/bin/osascript","-l","JavaScript","-e",MAC,
                desktop.toString(),directory.toString(),icon==null?"":icon.toString(),label,
                create?"yes":"no",link==null?"":link.toString()));
    }

    private static Result nativeResult(int status)throws IOException{
        return switch(status){
            case 0 -> Result.READY;
            case 2 -> Result.DIRECTORY_ONLY;
            case 3 -> Result.DEFAULT_ICON;
            default -> throw new IOException(I18n.t("系统没能设置桌面快捷方式"));
        };
    }

    static String shortcutName(String nickname){
        String safe=nickname.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]","_").strip();
        return (safe.isBlank()?I18n.t("小狗"):safe)+I18n.t("的家");
    }

    static Path desktopSymlink(Path desktop,Path directory,String label,boolean create)throws IOException{
        try(var entries=Files.newDirectoryStream(desktop)){
            for(Path entry:entries){
                if(!Files.isSymbolicLink(entry))continue;
                try{
                    Path target=desktop.resolve(Files.readSymbolicLink(entry)).normalize();
                    if(target.equals(directory))return entry;
                }catch(NoSuchFileException removed){
                    // The desktop entry may be renamed while the directory is being scanned.
                }
            }
        }
        if(!create)return null;
        for(int i=1;i<=100;i++){
            Path candidate=desktop.resolve(i==1?label:label+" ("+i+")");
            try{return Files.createSymbolicLink(candidate,directory);}
            catch(FileAlreadyExistsException occupied){/* Leave the existing item alone. */}
        }
        throw new IOException(I18n.t("桌面上已经有太多同名项目"));
    }

    private boolean decorateLinux(Path link,Path icon)throws IOException,InterruptedException{
        Path settings=directory.resolve(".directory");
        boolean managed=ownSettings(settings,StandardCharsets.UTF_8,"# "+MANAGED);
        if(managed){
            String value=icon.toString().replace("\\","\\\\").replace("\n","\\n");
            PetUpdates.replace(settings,("# "+MANAGED+"\n[Desktop Entry]\nIcon="+value+"\n")
                    .getBytes(StandardCharsets.UTF_8));
        }
        // Nautilus and desktop extensions can have separate metadata for the link and target.
        boolean metadataSet=false;
        for(Path path:new Path[]{directory,link}){
            try{
                if(run(new ProcessBuilder("gio","set","-n",path.toString(),"metadata::custom-icon",
                        icon.toUri().toASCIIString()))==0)metadataSet=true;
            }
            catch(IOException unavailable){break;}
        }
        return metadataSet || managed && java.util.Arrays.asList(
                System.getenv().getOrDefault("XDG_CURRENT_DESKTOP","").split(":")).contains("KDE");
    }

    private void applyWindowsFolderIcon(Path icon)throws IOException{
        Path settings=directory.resolve("desktop.ini");
        if(!ownSettings(settings,StandardCharsets.UTF_16,"; "+MANAGED))return;
        if(Files.exists(settings,LinkOption.NOFOLLOW_LINKS)){
            Files.setAttribute(settings,"dos:hidden",false);
            Files.setAttribute(settings,"dos:system",false);
        }
        String contents="; "+MANAGED+"\r\n[.ShellClassInfo]\r\nIconResource="+icon+",0\r\n";
        byte[] body=contents.getBytes(StandardCharsets.UTF_16LE);
        byte[] file=new byte[body.length+2];
        file[0]=(byte)0xff;file[1]=(byte)0xfe;
        System.arraycopy(body,0,file,2,body.length);
        PetUpdates.replace(settings,file);
        Files.setAttribute(settings,"dos:hidden",true);
        Files.setAttribute(settings,"dos:system",true);
        Files.setAttribute(directory,"dos:readonly",true);
    }

    private static boolean ownSettings(Path path,java.nio.charset.Charset charset,String marker)throws IOException{
        if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS))return true;
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return false;
        try(var reader=Files.newBufferedReader(path,charset)){
            return marker.equals(reader.readLine());
        }catch(java.nio.charset.CharacterCodingException foreign){
            return false;
        }
    }

    private int windows(String label,Path icon,boolean create)throws IOException,InterruptedException{
        var process=new ProcessBuilder("powershell.exe","-NoProfile","-NonInteractive","-Command",WINDOWS);
        process.environment().put("DESKPUP_HOME_TARGET",directory.toString());
        process.environment().put("DESKPUP_HOME_LABEL",label);
        process.environment().put("DESKPUP_HOME_ICON",icon==null?"":icon.toString());
        process.environment().put("DESKPUP_HOME_CREATE",create?"yes":"no");
        return run(process);
    }

    private static int run(ProcessBuilder builder)throws IOException,InterruptedException{
        var process=builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        return await(process);
    }

    private static Result macResult(ProcessBuilder builder)throws IOException,InterruptedException{
        var process=builder.start();
        if(await(process)!=0){
            String error=new String(process.getErrorStream().readNBytes(2048),StandardCharsets.UTF_8).strip();
            throw new IOException(error.isEmpty()?I18n.t("访达没能设置桌面替身"):error);
        }
        return switch(new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).strip()){
            case "ready" -> Result.READY;
            case "directory" -> Result.DIRECTORY_ONLY;
            case "default" -> Result.DEFAULT_ICON;
            default -> throw new IOException(I18n.t("访达返回了未知的替身状态"));
        };
    }

    private static int await(Process process)throws IOException,InterruptedException{
        try{
            if(!process.waitFor(12,TimeUnit.SECONDS))throw new IOException(I18n.t("系统设置图标超时"));
            return process.exitValue();
        }finally{
            if(process.isAlive())process.destroyForcibly();
        }
    }

    private static final String WINDOWS="""
        $ErrorActionPreference = 'Stop'
        $target = $env:DESKPUP_HOME_TARGET
        $desktop = [Environment]::GetFolderPath('DesktopDirectory')
        if (!$desktop -or !(Test-Path -LiteralPath $desktop -PathType Container)) { exit 2 }
        $shell = New-Object -ComObject WScript.Shell
        $link = $null
        foreach ($item in Get-ChildItem -LiteralPath $desktop -Filter '*.lnk' -File) {
            try {
                $candidate = $shell.CreateShortcut($item.FullName)
                if ($candidate.TargetPath -eq $target) { $link = $candidate; break }
            } catch { }
        }
        if (!$link) {
            if ($env:DESKPUP_HOME_CREATE -ne 'yes') { exit 2 }
            for ($i = 1; $i -le 100; $i++) {
                $name = $env:DESKPUP_HOME_LABEL
                if ($i -ne 1) { $name += " ($i)" }
                $path = Join-Path $desktop ($name + '.lnk')
                if (!(Test-Path -LiteralPath $path)) { $link = $shell.CreateShortcut($path); break }
            }
            if (!$link) { exit 1 }
            $link.TargetPath = $target
        }
        $link.Save()
        if (!$env:DESKPUP_HOME_ICON) { exit 3 }
        try {
            $link.IconLocation = $env:DESKPUP_HOME_ICON + ',0'
            $link.Save()
        } catch { exit 3 }
        exit 0
        """;

    private static final String MAC="""
        ObjC.import('AppKit');
        function run(args) {
            var desktop=args[0], target=args[1], png=args[2], label=args[3];
            var link=args[5];
            var manager=$.NSFileManager.defaultManager;
            var targetURL=$.NSURL.fileURLWithPath(target);
            if (!link) {
                var files=ObjC.deepUnwrap(manager.contentsOfDirectoryAtPathError(desktop,null));
                if (!files) throw Error('Desktop directory unavailable');
                for (var i=0;i<files.length;i++) {
                    try {
                        var path=desktop+'/'+files[i];
                        var url=$.NSURL.fileURLWithPath(path);
                        var isAlias=Ref();
                        if (!url.getResourceValueForKeyError(isAlias,$.NSURLIsAliasFileKey,null)
                                || !ObjC.unwrap(isAlias[0])) continue;
                        var resolved=$.NSURL.URLByResolvingAliasFileAtURLOptionsError(url,768,null);
                        if (ObjC.unwrap(resolved.path) === target) { link=path; break; }
                    } catch (invalidAlias) { /* Keep looking if a desktop alias is broken. */ }
                }
            }
            if (!link && args[4]==='yes') {
                var bookmark=targetURL.bookmarkDataWithOptionsIncludingResourceValuesForKeysRelativeToURLError(
                        1024,null,null,null);
                for (var n=1;n<=100;n++) {
                    var base=desktop+'/'+label+(n===1?'':' ('+n+')');
                    if (!manager.fileExistsAtPath(base) && !manager.fileExistsAtPath(base+'.alias')) {
                        link=base+'.alias';
                        if (!$.NSURL.writeBookmarkDataToURLOptionsError(
                                  bookmark,$.NSURL.fileURLWithPath(link),0,null)) throw Error('Alias creation failed');
                        break;
                    }
                }
                if (!link) throw Error('No free alias name');
            }
            if (!link) return 'directory';
            if (!png) return 'default';
            try {
                var workspace=$.NSWorkspace.sharedWorkspace;
                var image=$.NSImage.alloc.initWithContentsOfFile(png);
                workspace.setIconForFileOptions(image,target,0);
                return workspace.setIconForFileOptions(image,link,0)?'ready':'default';
            } catch (iconError) { return 'default'; }
        }
        """;
}
