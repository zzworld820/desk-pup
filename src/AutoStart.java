import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;

final class AutoStart {
    private static final String ID="local.deskpup.pet";
    private static final String OS=System.getProperty("os.name");
    private static final Path USER_HOME=Path.of(System.getProperty("user.home"));

    private AutoStart(){}

    static boolean supported(){return windows()||mac()||OS.equals("Linux");}

    private static boolean windows(){return OS.startsWith("Windows");}
    private static boolean mac(){return OS.startsWith("Mac");}

    static boolean enabled() throws IOException {
        if(windows())return Windows.registered();
        return Files.isRegularFile(entry(),LinkOption.NOFOLLOW_LINKS);
    }

    static void setEnabled(boolean enabled) throws IOException {
        if(windows()){
            if(enabled)Windows.enable(launchCommand());
            else Windows.disable();
            return;
        }
        Path file=entry();
        if(!enabled){
            Files.deleteIfExists(file);
            return;
        }
        List<String> command=launchCommand();
        Files.createDirectories(file.getParent());
        String contents=mac()?plist(command):desktopEntry(command);
        PetUpdates.replace(file,contents.getBytes(StandardCharsets.UTF_8));
    }

    private static Path entry(){
        if(mac())return USER_HOME.resolve("Library/LaunchAgents/"+ID+".plist");
        return linuxEntry(USER_HOME,System.getenv("XDG_CONFIG_HOME"));
    }

    static Path linuxEntry(Path home,String xdg){
        Path directory=xdg==null||xdg.isBlank()?home.resolve(".config"):Path.of(xdg);
        if(!directory.isAbsolute())directory=home.resolve(".config");
        return directory.resolve("autostart/"+ID+".desktop");
    }

    private static List<String> launchCommand() throws IOException {
        Path jar;
        try{jar=PetUpdates.launcher().toAbsolutePath();}
        catch(Exception failure){throw new IOException(I18n.t("找不到应用安装位置"),failure);}
        if(!Files.isRegularFile(jar))throw new IOException(I18n.t("请从打包后的应用打开"));
        Path parent=jar.getParent();
        if(windows()){
            Path launcher=parent.resolve("DeskPup.exe");
            if(Files.isRegularFile(launcher))return List.of(launcher.toString());
        }else if(mac() && parent.getFileName().toString().equals("Resources")){
            Path launcher=parent.resolve("../MacOS/DeskPup").normalize();
            if(Files.isExecutable(launcher))return List.of(launcher.toString());
        }
        Path java=Path.of(System.getProperty("java.home"),"bin",windows()?"javaw.exe":"java");
        if(!Files.isRegularFile(java))throw new IOException(I18n.t("找不到 Java 启动程序"));
        return List.of(java.toString(),"-jar",jar.toString());
    }

    static String desktopEntry(List<String> command){
        return """
                [Desktop Entry]
                Type=Application
                Name=工位小狗
                Comment=登录桌面后启动工位小狗
                Terminal=false
                Exec="""+command.stream().map(AutoStart::desktopArgument)
                        .collect(java.util.stream.Collectors.joining(" "))+"\n";
    }

    private static String desktopArgument(String argument){
        // Exec quoting is applied after general desktop-entry string unescaping.
        String quoted=argument.replace("%","%%").replace("\\","\\\\")
            .replace("\"","\\\"").replace("$","\\$").replace("`","\\`");
        return "\""+quoted.replace("\\","\\\\").replace("\n","\\n")
            .replace("\r","\\r").replace("\t","\\t")+"\"";
    }

    static String plist(List<String> command){
        String arguments=command.stream().map(argument->"<string>"+argument.replace("&","&amp;")
                .replace("<","&lt;").replace(">","&gt;")+"</string>\n")
                .collect(java.util.stream.Collectors.joining());
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0"><dict>
                <key>Label</key><string>local.deskpup.pet</string>
                <key>RunAtLoad</key><true/>
                <key>LimitLoadToSessionType</key><string>Aqua</string>
                <key>ProgramArguments</key><array>
                """+arguments+"</array></dict></plist>\n";
    }

    private static final class Windows {
        private static final Pointer HKCU=Pointer.createConstant((long)0x80000001);
        private static final WString RUN=new WString("Software\\Microsoft\\Windows\\CurrentVersion\\Run");
        private static final WString NAME=new WString("DeskPup");
        private static final int NOT_FOUND=2,REG_SZ=1,ANY_REGISTRY_TYPE=0xffff;
        private static final Registry REGISTRY=Native.load("Advapi32",Registry.class);

        private interface Registry extends StdCallLibrary {
            int RegGetValueW(Pointer key,WString subkey,WString value,int flags,
                             IntByReference kind,Pointer data,IntByReference size);
            int RegSetKeyValueW(Pointer key,WString subkey,WString value,int kind,Pointer data,int size);
            int RegDeleteKeyValueW(Pointer key,WString subkey,WString value);
        }

        static boolean registered() throws IOException {
            int result=REGISTRY.RegGetValueW(HKCU,RUN,NAME,ANY_REGISTRY_TYPE,null,null,new IntByReference());
            if(result==NOT_FOUND)return false;
            check(result);
            return true;
        }

        static void enable(List<String> arguments) throws IOException {
            String command=arguments.stream().map(arg->"\""+arg+"\"")
                    .collect(java.util.stream.Collectors.joining(" "));
            if(command.length()>260)throw new IOException(I18n.t("启动命令太长"));
            int length=(command.length()+1)*Native.WCHAR_SIZE;
            try(var data=new Memory(length)){
                data.setWideString(0,command);
                check(REGISTRY.RegSetKeyValueW(HKCU,RUN,NAME,REG_SZ,data,length));
            }
        }

        static void disable() throws IOException {
            int result=REGISTRY.RegDeleteKeyValueW(HKCU,RUN,NAME);
            if(result!=NOT_FOUND)check(result);
        }

        private static void check(int result) throws IOException {
            if(result!=0)throw new IOException(I18n.t("Windows 登录项错误码 ")+result);
        }
    }
}
