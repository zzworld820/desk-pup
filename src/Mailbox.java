import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Mailbox {
    enum State {
        WAITING("待发送"), CLOUD_QUEUED("云端暂存"), DELIVERED("已送达"), RECEIVED("已收到"), LOCAL("本地保存，未寄出");
        final String label;
        State(String label){this.label=label;}
        boolean cancellable(){return this==WAITING||this==CLOUD_QUEUED;}
    }
    record Entry(PetMail.Letter letter,State state,long changedAt) {}

    private final Gson json=new Gson();
    private final Path root,outbox,inbox;
    private final Map<UUID,Entry> outgoing=new LinkedHashMap<>();
    private final Map<String,Entry> incoming=new LinkedHashMap<>();
    private final Map<UUID,Entry> local=new LinkedHashMap<>();
    private long revision;

    Mailbox(Path home) throws IOException {
        root=Files.createDirectories(home.resolve("letters"));
        outbox=Files.createDirectories(root.resolve("outbox"));
        inbox=Files.createDirectories(root.resolve("inbox"));
        load(outbox,true);
        load(inbox,false);
        try(var files=Files.newDirectoryStream(root,"letter-*.properties")){
            for(Path file:files)try{
                var props=new Properties();
                try(var reader=Files.newBufferedReader(file)){props.load(reader);}
                String filename=file.getFileName().toString();
                UUID id=UUID.fromString(filename.substring(7,filename.length()-11));
                local.put(id,new Entry(new PetMail.Letter(id,null,null,props.getProperty("from",""),
                    props.getProperty("to",""),props.getProperty("date",""),props.getProperty("body","")),
                    State.LOCAL,Files.getLastModifiedTime(file).toMillis()));
            }catch(IOException|RuntimeException invalid){
                System.err.println("无法读取本地信件 "+file.getFileName());
            }
        }
    }

    private void load(Path directory,boolean sent) throws IOException {
        try(var files=Files.newDirectoryStream(directory,"*.json")){
            for(Path path:files)try{
                var entry=json.fromJson(Files.readString(path),Entry.class);
                if(entry==null || entry.letter()==null || !entry.letter().valid())continue;
                var letter=entry.letter();
                if(sent && (entry.state()==State.WAITING||entry.state()==State.CLOUD_QUEUED||entry.state()==State.DELIVERED))outgoing.put(letter.id(),entry);
                if(!sent && entry.state()==State.RECEIVED)incoming.put(incomingKey(letter),entry);
            }catch(IOException|RuntimeException invalid){
                System.err.println("无法读取邮件 "+path.getFileName());
            }
        }
    }

    synchronized boolean containsOutgoing(UUID id){return outgoing.containsKey(id);}

    synchronized void queue(PetMail.Letter letter) throws IOException {
        Entry existing=outgoing.get(letter.id());
        if(existing!=null){
            if(!existing.letter().equals(letter))throw new IOException(I18n.t("信件 ID 冲突"));
            return;
        }
        if(!letter.valid())throw new IOException(I18n.t("收信人或正文格式无效"));
        saveOutgoing(letter,State.WAITING);
    }

    synchronized void markCloudQueued(PetMail.Letter letter) throws IOException {
        Entry entry=outgoing.get(letter.id());
        if(entry!=null && entry.state()==State.WAITING && entry.letter().equals(letter)){
            saveOutgoing(letter,State.CLOUD_QUEUED);
        }
    }

    synchronized void delivered(PetMail.Letter letter) throws IOException {
        Entry entry=outgoing.get(letter.id());
        if(entry!=null && (entry.state()==State.WAITING||entry.state()==State.CLOUD_QUEUED) && entry.letter().equals(letter)){
            saveOutgoing(letter,State.DELIVERED);
        }
    }

    synchronized boolean deliveredById(UUID letterId) throws IOException {
        Entry entry=outgoing.get(letterId);
        if(entry!=null && (entry.state()==State.WAITING||entry.state()==State.CLOUD_QUEUED)){
            saveOutgoing(entry.letter(),State.DELIVERED);
            return true;
        }
        return false;
    }

    synchronized boolean cancelOutgoing(UUID letterId) throws IOException {
        Entry entry=outgoing.get(letterId);
        if(entry==null || !entry.state().cancellable())return false;
        Files.deleteIfExists(outbox.resolve(letterId+".json"));
        outgoing.remove(letterId);
        revision++;
        return true;
    }

    private void saveOutgoing(PetMail.Letter letter,State state) throws IOException {
        var entry=new Entry(letter,state,System.currentTimeMillis());
        store(outbox.resolve(letter.id()+".json"),entry);
        outgoing.put(letter.id(),entry);
        revision++;
    }

    synchronized boolean receive(PetMail.Letter letter) throws IOException {
        if(!letter.valid())throw new IOException(I18n.t("收到的信件无效"));
        String key=incomingKey(letter);
        Entry existing=incoming.get(key);
        if(existing!=null){
            if(!existing.letter().equals(letter))throw new IOException(I18n.t("信件 ID 冲突"));
            return false;
        }
        var entry=new Entry(letter,State.RECEIVED,System.currentTimeMillis());
        store(inbox.resolve(key+".json"),entry);
        incoming.put(key,entry);
        revision++;
        return true;
    }

    synchronized void addLocal(PetMail.Letter letter){
        local.put(letter.id(),new Entry(letter,State.LOCAL,System.currentTimeMillis()));
        revision++;
    }

    synchronized List<PetMail.Letter> pending(){
        return outgoing.values().stream()
                .filter(e->e.state()==State.WAITING)
                .sorted(Comparator.comparingLong(e->e.letter().timestamp(e.changedAt())))
                .map(Entry::letter).toList();
    }

    synchronized List<Entry> cloudQueued(){
        return outgoing.values().stream()
                .filter(e->e.state()==State.CLOUD_QUEUED)
                .sorted(Comparator.comparingLong(e->e.letter().timestamp(e.changedAt())))
                .toList();
    }

    synchronized long revision(){return revision;}

    synchronized List<Entry> entries(){
        return java.util.stream.Stream.of(outgoing.values(),incoming.values(),local.values())
            .flatMap(Collection::stream)
            .sorted(Comparator.comparingLong(Entry::changedAt).reversed()).toList();
    }

    private static String incomingKey(PetMail.Letter letter){return letter.sender()+"-"+letter.id();}

    private void store(Path path,Entry entry) throws IOException {
        PetUpdates.replace(path,json.toJson(entry).getBytes(StandardCharsets.UTF_8));
    }
}
