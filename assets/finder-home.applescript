on run argv
    set roomPath to item 1 of argv
    set requestKind to item 2 of argv
    set roomAlias to (POSIX file roomPath) as alias
    with timeout of 20 seconds
        tell application "Finder"
            if requestKind is "enter" then
                set picturePath to item 3 of argv
                set pictureAlias to (POSIX file picturePath) as alias
                set pictureLocation to pictureAlias as text
                open roomAlias
                activate
                if (count of Finder windows) is 0 then error "小屋窗口没有打开。"
                set roomWindow to front Finder window
                if ((target of roomWindow) as alias) is not roomAlias then error "访达没有打开小屋。"
                if collapsed of roomWindow then set collapsed of roomWindow to false
                set current view of roomWindow to icon view
                set background picture of icon view options of roomWindow to file pictureLocation
            else
                if not frontmost then return ""
                if (count of Finder windows) is 0 then return ""
                set roomWindow to front Finder window
                if collapsed of roomWindow then return ""
                try
                    if ((target of roomWindow) as alias) is not roomAlias then return ""
                on error
                    return ""
                end try
            end if
            set roomBounds to bounds of roomWindow
            set sideWidth to 160
            try
                set sideWidth to sidebar width of roomWindow
            end try
        end tell
    end timeout
    set {leftEdge, topEdge, rightEdge, bottomEdge} to roomBounds
    return (leftEdge as text) & "," & (topEdge as text) & "," & (rightEdge as text) & "," & (bottomEdge as text) & "," & (sideWidth as text)
end run
