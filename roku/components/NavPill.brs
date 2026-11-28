sub init()
    updateStyle()
end sub

sub updateStyle()
    surface = m.top.FindNode("surface")
    outline = m.top.FindNode("outline")
    label = m.top.FindNode("label")
    if surface = invalid or outline = invalid or label = invalid then return
    surface.width = m.top.width
    outline.width = m.top.width
    label.width = m.top.width
    surface.blendColor = "{{theme.surfaceHighlight}}"
    surface.opacity = 0
    outline.opacity = 0
    label.color = "{{theme.textSecondary}}"
    if m.top.active or m.top.accent
        surface.opacity = 1
        label.color = "{{theme.textPrimary}}"
    end if
    if m.top.accent then surface.blendColor = "{{theme.primary}}"
    if m.top.highlighted
        surface.opacity = 1
        surface.blendColor = "{{theme.primary}}"
        outline.opacity = 1
        label.color = "{{theme.textPrimary}}"
    end if
end sub
