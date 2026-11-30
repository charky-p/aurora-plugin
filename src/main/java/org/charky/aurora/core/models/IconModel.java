package org.charky.aurora.core.models;

import java.util.ArrayList;
import java.util.List;

public class IconModel {
    public String display;
    public String material;
    public List<String> lore = new ArrayList<>();
    public boolean glow;
    // What clicking it does ("to open"), shown as the last line: CLICK to open
    public String action;
}
