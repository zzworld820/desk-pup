import java.awt.Point;
import java.awt.Rectangle;

final class DesktopShell {
    static final String OS=System.getProperty("os.name");
    static final boolean MAC=OS.startsWith("Mac"), WINDOWS=OS.startsWith("Windows");
    record Dock(Rectangle bounds,Point trash) {}
    record Trash(long count,Point icon) {}

    private static final String MAC_DOCK="""
            tell application "System Events" to tell process "Dock"
                set dockList to list 1
                set {x, y} to position of dockList
                set {w, h} to size of dockList
                set answer to (x as text) & "," & y & "," & w & "," & h
                try
                    set binItem to first UI element of dockList whose subrole is "AXTrashDockItem"
                    set {tx, ty} to position of binItem
                    set {tw, th} to size of binItem
                    set answer to answer & "," & (tx + tw div 2) & "," & (ty + th div 2)
                end try
                return answer
            end tell
            """;

    static Dock dock(){
        if(!MAC)return null;
        String[] fields=Roaming.query("/usr/bin/osascript","-e",MAC_DOCK).split(",");
        if(fields.length!=4 && fields.length!=6)return null;
        try{
            int x=Integer.parseInt(fields[0]),y=Integer.parseInt(fields[1]);
            int w=Integer.parseInt(fields[2]),h=Integer.parseInt(fields[3]);
            if(w<24 || h<24)return null;
            Point trash=fields.length==6?new Point(Integer.parseInt(fields[4]),Integer.parseInt(fields[5])):null;
            return new Dock(new Rectangle(x,y,w,h),trash);
        }catch(NumberFormatException invalid){return null;}
    }

    static Trash trash(Dock dock,boolean windowsCoordinatesMatch){
        if(MAC){
            String count=Roaming.query("/usr/bin/osascript","-e","tell application \"Finder\" to count items of trash");
            Dock current=dock();
            return trashResult(count,current==null?null:current.trash());
        }
        if(WINDOWS){
            String response=Roaming.query("powershell.exe","-NoProfile","-NonInteractive","-Command",
                    """
                    [Console]::OutputEncoding = [Text.Encoding]::UTF8
                    $bin = (New-Object -ComObject Shell.Application).NameSpace(10)
                    if ($null -ne $bin) { $bin.Items().Count; $bin.Self.Name }
                    """);
            String[] fields=response.split("\\R",2);
            Trash current=trashResult(fields[0],null);
            if(current==null || fields.length!=2)return current;
            return new Trash(current.count(),DesktopIcons.position(fields[1],windowsCoordinatesMatch));
        }
        return null;
    }

    static Trash trashResult(String text,Point icon){
        try{
            long count=Long.parseLong(text.strip());
            return count<0?null:new Trash(count,icon);
        }catch(NumberFormatException unavailable){return null;}
    }
}
