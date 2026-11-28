sub init()
    m.top.scaleRotateCenter = [160, 118]
end sub

sub onContentChanged()
    item = m.top.itemContent
    if item = invalid then return
    m.top.FindNode("poster").uri = item.hdPosterUrl
    m.top.FindNode("title").text = item.title
    m.top.FindNode("status").text = item.statusText
    m.top.FindNode("status").color = item.statusInk
    m.top.FindNode("badge").blendColor = item.statusColor
    m.top.FindNode("subtitle").text = item.subtitleText
    sourceText = ""
    if item.sourceCount > 1 then sourceText = item.sourceCount.ToStr() + " SRC"
    if item.isFavorite then sourceText = "SAVED  " + sourceText
    m.top.FindNode("sources").text = sourceText
    m.top.FindNode("viewers").text = item.viewerText
end sub

sub onFocusChanged()
    ring = m.top.FindNode("focusRing")
    if ring = invalid then return
    amount = 0
    if m.top.rowListHasFocus then amount = m.top.focusPercent * m.top.rowFocusPercent
    ring.opacity = amount
    size = 1 + 0.025 * amount
    m.top.scale = [size, size]
end sub
