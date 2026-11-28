' Android TV's navigation, featured preview, status rows, and saved events.
sub initBrowse()
    m.catalog = invalid
    m.previewEvent = invalid
    m.activeTab = 0
    m.navIndex = 0
    m.heroAction = 0
    m.focusRegion = "nav"
    m.searchQuery = ""
    m.userNavigated = false
    m.favorites = {}
    if m.settings.Exists("favorites")
        saved = ParseJson(m.settings.Read("favorites"))
        if Type(saved) = "roAssociativeArray" then m.favorites = saved
    end if
    m.navButtons = []
    labels = ["{{nav.home}}", "{{nav.categories}}", "{{nav.channels}}", "{{nav.favorites}}", "{{nav.search}}", "{{action.refresh}}", "Settings"]
    widths = [92, 132, 110, 124, 100, 104, 112]
    x = 0
    for index = 0 to labels.Count() - 1
        pill = CreateObject("roSGNode", "NavPill")
        pill.text = labels[index]
        pill.width = widths[index]
        pill.translation = [x, 0]
        m.top.FindNode("navigation").AppendChild(pill)
        m.navButtons.Push(pill)
        x = x + widths[index] + 8
    end for
    m.watchButton = m.top.FindNode("watchButton")
    m.infoButton = m.top.FindNode("infoButton")
    m.rows.ObserveField("rowItemFocused", "onBrowseFocus")
    m.clockTimer = m.top.FindNode("clockTimer")
    m.clockTimer.ObserveField("fire", "updateClock")
    updateClock()
    m.clockTimer.control = "start"
    updateBrowseFocus()
end sub

sub updateClock()
    clock = CreateObject("roDateTime")
    clock.ToLocalTime()
    m.top.FindNode("clock").text = clock.AsTimeStringLoc("short-h24")
end sub

sub updateBrowseFocus()
    for index = 0 to m.navButtons.Count() - 1
        m.navButtons[index].active = index = m.activeTab
        m.navButtons[index].highlighted = m.focusRegion = "nav" and index = m.navIndex
    end for
    m.navButtons[5].text = "{{action.refresh}}"
    if m.pending then m.navButtons[5].text = "Syncing..."
    m.watchButton.highlighted = m.focusRegion = "hero" and m.heroAction = 0
    m.infoButton.highlighted = m.focusRegion = "hero" and m.heroAction = 1
end sub

sub focusNavigation()
    m.focusRegion = "nav"
    m.top.SetFocus(true)
    updateBrowseFocus()
end sub

sub focusHero()
    if m.previewEvent = invalid
        focusNavigation()
        return
    end if
    m.focusRegion = "hero"
    m.top.SetFocus(true)
    updateBrowseFocus()
end sub

sub focusRows()
    if m.rows.content = invalid
        focusNavigation()
        return
    end if
    if m.rows.content.GetChildCount() = 0
        focusNavigation()
        return
    end if
    m.focusRegion = "rows"
    m.rows.SetFocus(true)
    updateBrowseFocus()
end sub

sub activateNavigation()
    if m.navIndex = 5
        refreshCatalog()
    else if m.navIndex = 6
        showOptions()
    else
        m.activeTab = m.navIndex
        renderBrowse(false)
        if m.activeTab = 4
            showSearch()
        else
            focusHero()
        end if
    end if
    updateBrowseFocus()
end sub

sub showOptions()
    showDialog("Settings", "Playback bridge: " + m.bridgeUrl + Chr(10) + "Your computer must stay on while watching embedded streams.", ["Refresh events", "Playback bridge address", "Back"], "options")
end sub

sub showSearch()
    closeDialog()
    dialog = CreateObject("roSGNode", "StandardKeyboardDialog")
    dialog.title = "Search events and channels"
    dialog.text = m.searchQuery
    dialog.buttons = ["{{nav.search}}", "Cancel"]
    dialog.ObserveField("buttonSelected", "onDialogButton")
    dialog.ObserveField("wasClosed", "onDialogClosed")
    m.dialogMode = "search"
    m.top.dialog = dialog
end sub

sub applyFavorites()
    if m.catalog = invalid then return
    for each category in m.catalog.GetChildren(-1, 0)
        for each item in category.GetChildren(-1, 0)
            item.isFavorite = m.favorites.DoesExist(item.eventKey)
        end for
    end for
end sub

sub toggleFavorite()
    if m.selectedEvent = invalid then return
    key = m.selectedEvent.eventKey
    if m.favorites.DoesExist(key)
        m.favorites.Delete(key)
    else
        m.favorites[key] = true
    end if
    saved = m.settings.Write("favorites", FormatJson(m.favorites))
    if saved then saved = m.settings.Flush()
    applyFavorites()
    renderBrowse(true)
    if not saved then m.status.text = "Favorite updated for this session; could not save to Roku."
end sub

function browseRow(title as string) as object
    row = CreateObject("roSGNode", "ContentNode")
    row.title = title
    return row
end function

sub appendBrowseRow(root as object, row as object)
    if row.GetChildCount() = 0 then return
    row.title = row.title + " (" + row.GetChildCount().ToStr() + ")"
    root.AppendChild(row)
end sub

function copyBrowseContent(source as object) as object
    ' Node.clone() omits custom fields, including embedUrl on playback sources.
    copy = CreateObject("roSGNode", "ContentNode")
    fields = source.GetFields()
    fields.Delete("change")
    fields.Delete("focusedChild")
    for each name in fields
        if copy.HasField(name)
            copy[name] = fields[name]
        else
            custom = {}
            custom[name] = fields[name]
            copy.AddFields(custom)
        end if
    end for
    for each child in source.GetChildren(-1, 0)
        copy.AppendChild(copyBrowseContent(child))
    end for
    return copy
end function

function buildBrowseContent() as object
    content = CreateObject("roSGNode", "ContentNode")
    if m.catalog = invalid then return content
    if m.activeTab = 1 then return copyBrowseContent(m.catalog)
    live = browseRow("Live now")
    upcoming = browseRow("Coming up")
    channels = browseRow("{{nav.channels}}")
    ended = browseRow("Recently ended")
    favorites = browseRow("Your favorites")
    results = browseRow("Search: " + m.searchQuery)
    for each category in m.catalog.GetChildren(-1, 0)
        for each item in category.GetChildren(-1, 0)
            if m.activeTab = 3
                if item.isFavorite then favorites.AppendChild(copyBrowseContent(item))
            else if m.activeTab = 4
                if m.searchQuery <> "" and Instr(1, item.searchText, LCase(m.searchQuery)) > 0 then results.AppendChild(copyBrowseContent(item))
            else if item.statusText = "24/7"
                channels.AppendChild(copyBrowseContent(item))
            else if m.activeTab = 0
                if item.statusText = "LIVE"
                    live.AppendChild(copyBrowseContent(item))
                else if item.statusText = "UPCOMING"
                    upcoming.AppendChild(copyBrowseContent(item))
                else
                    ended.AppendChild(copyBrowseContent(item))
                end if
            end if
        end for
    end for
    if m.activeTab = 0
        appendBrowseRow(content, live)
        appendBrowseRow(content, upcoming)
        appendBrowseRow(content, channels)
        appendBrowseRow(content, ended)
    else if m.activeTab = 2
        appendBrowseRow(content, channels)
    else if m.activeTab = 3
        appendBrowseRow(content, favorites)
    else if m.activeTab = 4
        appendBrowseRow(content, results)
    end if
    return content
end function

sub renderBrowse(preserve as boolean)
    m.catalogDirty = false
    focused = m.rows.rowItemFocused
    content = buildBrowseContent()
    m.rows.content = content
    hasEvents = content.GetChildCount() > 0
    m.rows.visible = hasEvents
    m.top.FindNode("emptyState").visible = not hasEvents
    if hasEvents
        rowIndex = 0
        itemIndex = 0
        if preserve and focused.Count() = 2
            rowIndex = focused[0]
            if rowIndex < 0 then rowIndex = 0
            if rowIndex >= content.GetChildCount() then rowIndex = content.GetChildCount() - 1
            itemIndex = focused[1]
            if itemIndex < 0 then itemIndex = 0
            if itemIndex >= content.GetChild(rowIndex).GetChildCount() then itemIndex = content.GetChild(rowIndex).GetChildCount() - 1
        end if
        m.rows.jumpToRowItem = [rowIndex, itemIndex]
        updateHero(content.GetChild(rowIndex).GetChild(itemIndex))
    else
        showEmptyBrowse()
    end if
    if m.catalog <> invalid
        names = ["{{nav.home}}", "{{nav.categories}}", "{{nav.channels}}", "{{nav.favorites}}", "{{nav.search}}"]
        m.status.text = names[m.activeTab] + " | " + m.catalog.eventCount.ToStr() + " events | " + m.catalog.playableCount.ToStr() + " with sources"
    end if
    updateBrowseFocus()
end sub

sub showEmptyBrowse()
    titles = ["No events right now", "No categories right now", "No 24/7 channels right now", "Save your front-row seats.", "Find your next broadcast."]
    hints = ["Select Refresh to check the schedule again.", "Select Refresh to check the schedule again.", "Select Refresh to check for channels.", "Open Sources & info on an event and choose Add to favorites.", "Select Search above to find a team, event, league, or channel."]
    title = titles[m.activeTab]
    hint = hints[m.activeTab]
    if m.activeTab = 4 and m.searchQuery <> ""
        title = "No results for " + m.searchQuery
        hint = "Select Search and try another team, league, or channel name."
    end if
    m.previewEvent = invalid
    m.watchButton.visible = false
    m.infoButton.visible = false
    m.top.FindNode("heroPoster").uri = ""
    m.top.FindNode("heroTitle").text = title
    m.top.FindNode("heroMeta").text = hint
    m.top.FindNode("heroStatus").text = "DISCOVER"
    m.top.FindNode("heroStatus").color = "{{theme.onSecondary}}"
    m.top.FindNode("heroBadge").blendColor = "{{theme.secondary}}"
    m.top.FindNode("heroCategory").text = "{{app.name}}"
    m.top.FindNode("emptyTitle").text = title
    m.top.FindNode("emptyHint").text = hint
end sub

sub onBrowseFocus()
    item = focusedBrowseEvent()
    if item <> invalid then updateHero(item)
end sub

function focusedBrowseEvent() as dynamic
    position = m.rows.rowItemFocused
    if position.Count() <> 2 or m.rows.content = invalid then return invalid
    row = m.rows.content.GetChild(position[0])
    if row = invalid then return invalid
    return row.GetChild(position[1])
end function

sub updateHero(item as object)
    m.previewEvent = item
    m.top.FindNode("heroPoster").uri = item.hdPosterUrl
    m.top.FindNode("heroTitle").text = item.title
    m.top.FindNode("heroStatus").text = item.statusText
    m.top.FindNode("heroStatus").color = item.statusInk
    m.top.FindNode("heroBadge").blendColor = item.statusColor
    category = item.categoryName
    if item.leagueText <> category then category = category + " | " + item.leagueText
    if item.isFavorite then category = category + " | SAVED"
    m.top.FindNode("heroCategory").text = category
    meta = item.scheduleText + " | " + item.sourceCount.ToStr() + " sources"
    if item.viewerText <> "" then meta = meta + " | " + item.viewerText
    m.top.FindNode("heroMeta").text = meta
    m.watchButton.visible = true
    m.infoButton.visible = true
    m.watchButton.text = "{{action.watch}}"
    if item.sourceCount = 0 then m.watchButton.text = "View event"
end sub

sub activateHero()
    if m.previewEvent = invalid then return
    m.selectedEvent = m.previewEvent
    if m.heroAction = 0 and m.selectedEvent.GetChildCount() > 0
        m.currentSource = m.selectedEvent.GetChild(0)
        playSource()
    else
        showSources()
    end if
end sub

function handleBrowseKey(key as string) as boolean
    m.userNavigated = true
    if m.focusRegion = "nav"
        if key = "left"
            m.navIndex = m.navIndex - 1
            if m.navIndex < 0 then m.navIndex = 0
        else if key = "right"
            m.navIndex = m.navIndex + 1
            if m.navIndex >= m.navButtons.Count() then m.navIndex = m.navButtons.Count() - 1
        else if key = "down"
            focusHero()
        else if key = "OK"
            activateNavigation()
        else
            return false
        end if
        updateBrowseFocus()
        return true
    else if m.focusRegion = "hero"
        if key = "up"
            focusNavigation()
        else if key = "down"
            focusRows()
        else if key = "left"
            m.heroAction = 0
        else if key = "right"
            m.heroAction = 1
        else if key = "OK"
            activateHero()
        else if key = "back"
            focusNavigation()
        else
            return false
        end if
        updateBrowseFocus()
        return true
    else if m.focusRegion = "rows"
        if key = "up"
            position = m.rows.rowItemFocused
            if position.Count() = 2
                if position[0] > 0 then return false
            end if
            focusHero()
            return true
        else if key = "back"
            focusNavigation()
            return true
        end if
    end if
    return false
end function
