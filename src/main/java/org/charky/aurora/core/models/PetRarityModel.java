package org.charky.aurora.core.models;

// A pet rarity, see pet_rarities.csv: how likely a found pet is to be it, and what it
// multiplies the pet's stats and sell price by
public class PetRarityModel {
    public String name;
    public String colour;
    public double weight;
    public double multiplier = 1.0;
}
