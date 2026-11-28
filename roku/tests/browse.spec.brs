' Exercise the actual browse controller with content nodes, without a TV.
sub expect(condition as boolean, message as string)
    if condition then return
    print "FAIL: " + message
    failure = invalid
    failure.raise()
end sub

function eventFixture(key as string, title as string, status as string) as object
    item = CreateObject("roSGNode", "ContentNode")
    item.title = title
    item.AddFields({ eventKey: key, statusText: status, searchText: LCase(title + " basketball NBA"), isFavorite: false })
    source = item.CreateChild("ContentNode")
    source.title = "English HD"
    source.url = "https://example.com/stream.m3u8"
    source.AddFields({ embedUrl: "https://example.com/embed" })
    return item
end function

sub main()
    m.catalog = CreateObject("roSGNode", "ContentNode")
    sport = m.catalog.CreateChild("ContentNode")
    sport.title = "Basketball"
    sport.AppendChild(eventFixture("live", "Lakers vs Warriors", "LIVE"))
    sport.AppendChild(eventFixture("next", "Celtics vs Bulls", "UPCOMING"))
    sport.AppendChild(eventFixture("channel", "NBA TV", "24/7"))
    sport.AppendChild(eventFixture("past", "Yesterday's game", "ENDED"))
    m.favorites = {}
    m.searchQuery = ""
    m.activeTab = 0
    home = buildBrowseContent()
    expect(home.GetChildCount() = 4, "Home groups broadcasts by their status")
    expect(home.GetChild(0).GetChild(0).eventKey = "live", "Live events lead Home")
    expect(home.GetChild(1).GetChild(0).eventKey = "next", "Upcoming events have their own row")
    expect(home.GetChild(2).GetChild(0).eventKey = "channel", "Always-on channels have their own row")
    expect(home.GetChild(0).GetChild(0).GetChild(0).url = "https://example.com/stream.m3u8", "Filtering preserves playback sources")
    expect(home.GetChild(0).GetChild(0).GetChild(0).embedUrl = "https://example.com/embed", "Filtering preserves the bridge's custom embed URL field")
    expect(sport.GetChildCount() = 4, "Filtering does not move events out of the original catalog")

    m.activeTab = 1
    categories = buildBrowseContent()
    expect(categories.GetChildCount() = 1, "Categories preserve sport groupings")
    expect(categories.GetChild(0).title = "Basketball", "Category names survive cloning")
    expect(categories.GetChild(0).GetChildCount() = 4, "Categories include all event statuses")

    m.activeTab = 2
    channels = buildBrowseContent()
    expect(channels.GetChildCount() = 1, "24/7 TV has a channel row")
    expect(channels.GetChild(0).GetChildCount() = 1, "24/7 TV excludes scheduled events")
    expect(channels.GetChild(0).GetChild(0).eventKey = "channel", "24/7 TV contains the always-on channel")

    m.activeTab = 3
    favorites = buildBrowseContent()
    expect(favorites.GetChildCount() = 0, "A new viewer has an empty Favorites view")
    m.favorites["next"] = true
    applyFavorites()
    favorites = buildBrowseContent()
    expect(favorites.GetChild(0).GetChildCount() = 1, "Favorites only shows saved events")
    expect(favorites.GetChild(0).GetChild(0).eventKey = "next", "The saved event is selected by its stable ID")
    expect(favorites.GetChild(0).GetChild(0).isFavorite, "The saved badge survives filtering")
    m.favorites.Delete("next")
    applyFavorites()
    expect(buildBrowseContent().GetChildCount() = 0, "Removing the last favorite restores the empty state")

    m.activeTab = 4
    m.searchQuery = "WARRIORS"
    results = buildBrowseContent()
    expect(results.GetChild(0).GetChildCount() = 1, "Search matches event names without regard to case")
    m.searchQuery = "nba"
    expect(buildBrowseContent().GetChild(0).GetChildCount() = 4, "Search also matches league metadata")
    m.searchQuery = "no matching event"
    expect(buildBrowseContent().GetChildCount() = 0, "A failed search has no stale results")
    m.searchQuery = ""
    expect(buildBrowseContent().GetChildCount() = 0, "Empty search prompts for a query")

    m.top = { focused: false, SetFocus: sub(value): m.focused = value: end sub }
    m.rows = { content: home, rowItemFocused: [0, 0], focused: false, SetFocus: sub(value): m.focused = value: end sub }
    m.navButtons = []
    for index = 0 to 6
        m.navButtons.Push({ active: false, highlighted: false, text: "" })
    end for
    m.watchButton = { highlighted: false }
    m.infoButton = { highlighted: false }
    m.pending = false
    m.activeTab = 0
    m.navIndex = 0
    m.heroAction = 0
    m.previewEvent = home.GetChild(0).GetChild(0)
    m.focusRegion = "nav"
    expect(handleBrowseKey("left"), "Navigation handles Left")
    expect(m.navIndex = 0, "Left does not leave the first tab")
    m.navIndex = 6
    handleBrowseKey("right")
    expect(m.navIndex = 6, "Right does not leave the final tab")
    handleBrowseKey("down")
    expect(m.focusRegion = "hero", "Down moves from navigation to the featured event")
    handleBrowseKey("right")
    expect(m.heroAction = 1 and m.infoButton.highlighted, "Right highlights Sources & info")
    handleBrowseKey("down")
    expect(m.focusRegion = "rows" and m.rows.focused, "Down moves from the feature to event cards")
    m.rows.rowItemFocused = [1, 0]
    expect(not handleBrowseKey("up"), "Up within the rows stays with native RowList navigation")
    m.rows.rowItemFocused = [0, 0]
    handleBrowseKey("up")
    expect(m.focusRegion = "hero", "Up from the first row returns to the featured event")
    handleBrowseKey("back")
    expect(m.focusRegion = "nav", "Back from the feature returns to navigation")
    m.previewEvent = invalid
    handleBrowseKey("down")
    expect(m.focusRegion = "nav", "An empty view keeps navigation accessible")
    print "PASS: status rows, sources, categories, 24/7 TV, favorites, search, and remote focus"
end sub
