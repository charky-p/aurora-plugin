package org.charky.aurora.core.models;

import java.util.ArrayList;
import java.util.List;

public class ToolModel {
    public String name;
    public String kind;
    public String item;
    public List<String> materials = new ArrayList<>();
    // What one level of the tool gives of each stat
    public java.util.Map<String, Double> per_level = new java.util.LinkedHashMap<>();
}
