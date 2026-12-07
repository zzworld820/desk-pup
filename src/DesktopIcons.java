import java.awt.Point;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class DesktopIcons {
    private static final String MAC_POSITION="""
            on run argv
                set iconName to item 1 of argv
                tell application "Finder"
                    set coords to desktop position of item iconName of desktop
                end tell
                return (item 1 of coords as text) & "," & (item 2 of coords as text)
            end run
            """;

    private static final String WINDOWS_POSITION="""
            Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
            $wanted = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('__ICON_NAME__'))
            $stem = [IO.Path]::GetFileNameWithoutExtension($wanted)
            $scope = [Windows.Automation.TreeScope]
            $ae = [Windows.Automation.AutomationElement]
            $all = [Windows.Automation.Condition]::TrueCondition
            $list = [Windows.Automation.PropertyCondition]::new($ae::ClassNameProperty, 'SysListView32')
            $exact = @()
            $withoutExtension = @()
            foreach ($window in $ae::RootElement.FindAll($scope::Children, $all)) {
                if ($window.Current.ClassName -notin 'Progman', 'WorkerW') { continue }
                foreach ($icons in $window.FindAll($scope::Descendants, $list)) {
                    foreach ($icon in $icons.FindAll($scope::Children, $all)) {
                        $item = $icon.Current
                        if ($item.IsOffscreen -or $item.ControlType -ne [Windows.Automation.ControlType]::ListItem) { continue }
                        $r = $item.BoundingRectangle
                        if ($r.IsEmpty -or $r.Width -le 0 -or $r.Height -le 0) { continue }
                        $position = '{0},{1}' -f [int]($r.X+$r.Width/2), [int]($r.Y+$r.Height/2)
                        if ($item.Name -eq $wanted) { $exact += $position }
                        elseif ($item.Name -eq $stem) { $withoutExtension += $position }
                    }
                }
            }
            if ($exact.Count -eq 1) { $exact[0] }
            elseif ($exact.Count -eq 0 -and $withoutExtension.Count -eq 1) { $withoutExtension[0] }
            """;

    static Point position(String name,boolean windowsCoordinatesMatch){
        String os=System.getProperty("os.name");
        if(os.startsWith("Mac")){
            return parse(Roaming.query("/usr/bin/osascript","-e",MAC_POSITION,name));
        }
        if(os.startsWith("Windows") && windowsCoordinatesMatch){
            var base64=Base64.getEncoder();
            String encodedName=base64.encodeToString(name.getBytes(StandardCharsets.UTF_8));
            String script=WINDOWS_POSITION.replace("__ICON_NAME__",encodedName);
            String command=base64.encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            return parse(Roaming.query("powershell.exe","-NoProfile","-NonInteractive","-EncodedCommand",command));
        }
        return null;
    }

    static Point parse(String raw){
        if(!raw.matches("-?\\d+,-?\\d+"))return null;
        String[] xy=raw.split(",");
        try{
            int x=Integer.parseInt(xy[0]),y=Integer.parseInt(xy[1]);
            return x==-1&&y==-1?null:new Point(x,y);
        }catch(NumberFormatException invalid){return null;}
    }
}
