on run argv
    set roomPath to item 1 of argv
    set requestKind to item 2 of argv
    set imageWidth to (item 3 of argv) as integer
    set imageHeight to (item 4 of argv) as integer
    set toolbarHeight to (item 5 of argv) as integer
    set roomAlias to (POSIX file roomPath) as alias
    set decorState to "not-checked"
    with timeout of 20 seconds
        tell application "Finder"
            if requestKind is "enter" then
                set picturePath to item 6 of argv
                set pictureAlias to (POSIX file picturePath) as alias
                open roomAlias
                activate
                if (count of Finder windows) is 0 then error "小屋窗口没有打开。"
                set roomWindow to front Finder window
                if ((target of roomWindow) as alias) is not roomAlias then error "访达没有打开小屋。"
                if collapsed of roomWindow then set collapsed of roomWindow to false
                set toolbar visible of roomWindow to true
                set statusbar visible of roomWindow to false
                set pathbar visible of roomWindow to false
                set current view of roomWindow to icon view
                set decorState to my decorateRoom(roomAlias, roomWindow, pictureAlias)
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
            set sideWidth to 160
            try
                set sideWidth to sidebar width of roomWindow
            end try
            set {windowLeft, windowTop, windowRight, windowBottom} to bounds of roomWindow
            set wantedRight to windowLeft + sideWidth + imageWidth
            set wantedBottom to windowTop + toolbarHeight + imageHeight
            if windowRight is not wantedRight or windowBottom is not wantedBottom then
                try
                    set bounds of roomWindow to {windowLeft, windowTop, wantedRight, wantedBottom}
                end try
            end if
            set roomBounds to bounds of roomWindow
        end tell
    end timeout
    set {leftEdge, topEdge, rightEdge, bottomEdge} to roomBounds
    return (leftEdge as text) & "," & (topEdge as text) & "," & (rightEdge as text) & "," & (bottomEdge as text) & "," & (sideWidth as text) & "," & decorState
end run

on decorateRoom(roomAlias, roomWindow, pictureAlias)
    tell application "Finder"
        try
            set background picture of icon view options of roomWindow to pictureAlias
        on error
            return "unconfirmed"
        end try
        try
            update roomAlias
        end try
        try
            -- Rebuild the icon view in this window so a previously open view reloads its artwork.
            set current view of roomWindow to list view
            set current view of roomWindow to icon view
            set shownPicture to (background picture of icon view options of roomWindow) as alias
            if (shownPicture as text) is (pictureAlias as text) then return "applied"
        end try
    end tell
    return "unconfirmed"
end decorateRoom
