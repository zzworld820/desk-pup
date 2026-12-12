import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.jar.JarInputStream;
import static java.nio.file.StandardCopyOption.*;

final class PetUpdates {
    enum Kind { STYLE, APP }
    static final int BASE_VERSION = 58;
    static final int MAX_APP = 32 * 1024 * 1024;
    static final String BASE_JAR = "desk.base.jar";
    record Bundle(Kind kind, int version, byte[] payload, byte[] wire) {}
    final Path dir;
    final EnumMap<Kind,Bundle> latest = new EnumMap<>(Kind.class);
    volatile int active;
    PetUpdates(Path home) throws IOException {
        dir = Files.createDirectories(home.resolve("updates"));
        active = Integer.getInteger("desk.app.version", BASE_VERSION);
        for (Kind kind : Kind.values()) {
            try { latest.put(kind, read(file(kind), kind)); } catch (Exception ignored) {}
        }
        // A running upgrade may still have its signed activation file after cache cleanup.
        if(get(Kind.APP)==null || get(Kind.APP).version()<active){
            try {
                Bundle running=read(dir.resolve("active.pup"),Kind.APP);
                if(running.version()==active)latest.put(Kind.APP,running);
            } catch(Exception absent) { /* Fresh installations have no activation file. */ }
        }
        try {
            Bundle installed=read(launcher().resolveSibling("release.pup"),Kind.APP);
            if(installed.version()==BASE_VERSION && (get(Kind.APP)==null || get(Kind.APP).version()<installed.version()))
                latest.put(Kind.APP,installed);
        } catch(Exception absent) { /* Development builds can run without a release bundle. */ }
    }
    Path file(Kind kind) { return dir.resolve(kind.name()+".pup"); }
    static int limit(Kind kind) { return kind == Kind.APP ? MAX_APP : 8192; }
    static Bundle read(Path file, Kind kind) throws Exception {
        try (var in = Files.newInputStream(file)) { return verify(in,kind); }
    }
    static Bundle readDropped(Path file) throws Exception {
        try(var in=new BufferedInputStream(Files.newInputStream(file))){
            in.mark(80);
            byte[] prefix=in.readNBytes(80);
            if(prefix.length!=80)throw new IOException(I18n.t("更新头不完整"));
            String kind=new String(prefix,64,5,java.nio.charset.StandardCharsets.US_ASCII);
            in.reset();
            return switch(kind){
                case "APP  " -> verify(in,Kind.APP);
                case "STYLE" -> verify(in,Kind.STYLE);
                default -> throw new IOException(I18n.t("更新类型无效"));
            };
        }
    }
    // Wire format: 64-byte Ed25519 signature, then signed ASCII header and payload.
    static Bundle verify(InputStream in, Kind kind) throws Exception {
        byte[] sig = in.readNBytes(64);
        byte[] header = in.readNBytes(16);
        String h = new String(header, java.nio.charset.StandardCharsets.US_ASCII);
        if (!h.matches((kind==Kind.APP?"APP  ":"STYLE")+" [0-9]{9}\n")) throw new IOException(I18n.t("更新头无效"));
        int version = Integer.parseInt(h.substring(6,15));
        if(version<=0) throw new IOException(I18n.t("版本无效"));
        byte[] payload = in.readNBytes(limit(kind)+1);
        if(payload.length==0 || payload.length>limit(kind)) throw new IOException(I18n.t("更新大小无效"));
        byte[] key;
        try(var resource=PetUpdates.class.getResourceAsStream("/release-key.der")) { key=resource.readAllBytes(); }
        var verifier=Signature.getInstance("Ed25519");
        verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key)));
        verifier.update(header); verifier.update(payload);
        if(!verifier.verify(sig)) throw new SignatureException(I18n.t("签名无效"));
        if(kind==Kind.STYLE) style(payload);
        else try(var jar=new JarInputStream(new ByteArrayInputStream(payload))) {
            if(jar.getManifest()==null || !"Pup".equals(jar.getManifest().getMainAttributes().getValue("Main-Class")))
                throw new IOException(I18n.t("应用入口无效"));
        }
        var wire=new ByteArrayOutputStream(); wire.write(sig); wire.write(header); wire.write(payload);
        return new Bundle(kind,version,payload,wire.toByteArray());
    }
    static Properties style(byte[] bytes) throws IOException {
        var props=new Properties();
        props.load(new InputStreamReader(new ByteArrayInputStream(bytes), java.nio.charset.StandardCharsets.UTF_8));
        if(props.isEmpty()) throw new IOException(I18n.t("形象包为空"));
        for(String key:props.stringPropertyNames()) {
            String value=props.getProperty(key);
            if(!Set.of("coat","cream","art").contains(key) ||
                !(key.equals("art") ? Set.of("terrier","classic","chestnut","sesame").contains(value) : value.matches("#[0-9A-Fa-f]{6}")))
                throw new IOException(I18n.t("形象属性无效"));
        }
        return props;
    }
    synchronized Bundle get(Kind kind) { return latest.get(kind); }
    synchronized int version(Kind kind) {
        Bundle b=get(kind);
        return Math.max(kind==Kind.APP?active:0,b==null?0:b.version());
    }
    synchronized boolean accept(Bundle b) throws IOException {
        if(b.version()<=version(b.kind())) return false;
        replace(file(b.kind()),b.wire()); latest.put(b.kind(),b); return true;
    }
    static void replace(Path target,byte[] bytes) throws IOException {
        Path tmp=Files.createTempFile(target.getParent(),"update-",".tmp");
        try { Files.write(tmp,bytes); Files.move(tmp,target,ATOMIC_MOVE,REPLACE_EXISTING); }
        finally { Files.deleteIfExists(tmp); }
    }
    void activate(Bundle b) throws Exception {
        Path current=dir.resolve("active.pup");
        if(Files.exists(current))replace(dir.resolve("previous.pup"),read(current,Kind.APP).wire());
        replace(current,b.wire());
    }
    void undoActivation(int version){
        try{rollback(dir,version);}catch(Exception e){System.err.println("恢复旧版失败 "+e);}
    }
    private static boolean rollback(Path dir,int version)throws Exception{
        Path current=dir.resolve("active.pup"),previous=dir.resolve("previous.pup");
        if(read(current,Kind.APP).version()!=version)return false;
        if(Files.exists(previous)){
            Bundle b=read(previous,Kind.APP);
            if(b.version()<version){replace(current,b.wire());Files.delete(previous);return true;}
        }
        Files.delete(current);return false;
    }
    static Path launcher() throws Exception {
        return Path.of(System.getProperty(BASE_JAR,Path.of(Pup.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString()));
    }
    static Process launch(Path jar,String... options) throws IOException {
        var cmd=new ArrayList<String>();
        cmd.add(Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString());
        cmd.add("-Ddesk.home="+Pup.home.toAbsolutePath());
        cmd.addAll(List.of(options));cmd.add("-jar");cmd.add(jar.toString());
        return new ProcessBuilder(cmd).inheritIO().start();
    }
    // The installed jar stays available as the recovery launcher on every platform.
    static boolean launchActive() throws Exception {
        if(System.getProperty(BASE_JAR)!=null) return false;
        Path dir=Pup.home.resolve("updates"), active=dir.resolve("active.pup");
        if(!Files.exists(active)) return false;
        try {
            Bundle b=read(active,Kind.APP);
            if(b.version()<=BASE_VERSION) return false;
            Path jar=Files.createTempFile(dir,"session-",".jar");
            try {
                Files.write(jar,b.payload());
                Process child=launch(jar,"-D"+BASE_JAR+"="+launcher(),"-Ddesk.app.version="+b.version(),"-Ddesk.wait.lock="+Boolean.getBoolean("desk.wait.lock"));
                if(child.waitFor()==0) return true;
            } finally { Files.deleteIfExists(jar); }
            if(rollback(dir,b.version()))return launchActive();
        } catch(IOException | GeneralSecurityException invalid) { System.err.println("更新启动失败，恢复内置版本"); }
        return false;
    }
}
