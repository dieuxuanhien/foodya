package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.domain.entities.MenuItem;
import com.foodya.backend.domain.entities.Restaurant;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only constrain names for explicit requests. The input has already been folded to whole words. */
record DishRequest(String exact, List<String> families, String restaurant, boolean dessert, boolean fruit,
                   boolean meal, boolean soup, Set<String> cuisines) {
    private static final Map<String, String> CUISINES = Map.ofEntries(
            Map.entry("mon viet", "vietnamese"), Map.entry("do an viet", "vietnamese"),
            Map.entry("mon nhat", "japanese"), Map.entry("do an nhat", "japanese"),
            Map.entry("han quoc", "korean"), Map.entry("mon han", "korean"),
            Map.entry("mon y", "italian"), Map.entry("pizza y", "italian"),
            Map.entry("trung hoa", "chinese"), Map.entry("trung quoc", "chinese"),
            Map.entry("mon thai", "thai"), Map.entry("thai lan", "thai"),
            Map.entry("mon an do", "indian"), Map.entry("ca ri an do", "indian"), Map.entry("do an nhanh", "fast food"));
    private static final Pattern DRINK = Pattern.compile(
            "\\b(?:tra|tea|latte|espresso|ca phe|coffee|nuoc ep|juice|soda|nuoc mia|sinh to|soy milk|sua dau nanh)\\b");
    private static final Pattern SOUP = Pattern.compile(
            "\\b(?:soup|sup|canh|pho(?! mai\\b)|bun bo|ramen|hu tieu|tom yum)\\b");
    private static final Pattern SHOP = Pattern.compile(
            "\\b(?:tu|tai|from) (?:nha hang|quan|restaurant) (.+)");
    private static final Pattern DESSERT = Pattern.compile(
            "\\b(?:che|kem|pudding|tiramisu|flan|dessert|trang mieng|banh ngot|banh kem|xoi xoai|sua chua)\\b");
    private static final Pattern FRUIT = Pattern.compile(
            "\\b(?:hoa qua|trai cay|fruit|sinh to|nuoc ep|xoai|dua hau|thanh long|dau tay|chuoi|mango|avocado)\\b");
    private static final Pattern FAMILY = Pattern.compile(
            "\\b(?:pho(?! mai\\b)|pizza|burger|sushi|ramen|bun bo|bun cha|com tam|banh mi|banh xeo|hu tieu|tra sua|ca ri)\\b");
    private static final Pattern ONLY = Pattern.compile(
            "\\b(?:chi (?:tim|lay|muon|goi)(?: dung)?(?: mon)?|(?:tim )?dung mon|only|exactly) (.+)");
    private static final Pattern QUALIFIER = Pattern.compile(
            " (?:duoi|tren|toi da|gia|o quan|tai quan|gan day|dang mo|khong cay|under|near|from|neu)\\b");

    static DishRequest parse(String words) {
        String name = "";
        Matcher only = ONLY.matcher(words);
        if (only.find()) {
            name = only.group(1);
            if (name.equals("nay") || name.equals("do")) {
                String prefix = words.substring(0, only.start()).strip();
                name = prefix.replaceFirst("^.*\\b(?:goi|an|tim|muon) (?:mon |banh )?", "");
            }
            name = QUALIFIER.split(name, 2)[0];
        }
        String positive = words.replaceAll("\\b(?:khong|tru|no|without) (?:an )?\\w+", "");
        List<String> families = FAMILY.matcher(positive).results().map(m -> m.group()).distinct().toList();
        Matcher shop = SHOP.matcher(words);
        String restaurant = shop.find() ? QUALIFIER.split(shop.group(1), 2)[0] : "";
        String padded = " " + positive + " ";
        Set<String> cuisines = new HashSet<>();
        CUISINES.forEach((hint, cuisine) -> {
            if (padded.contains(" " + hint + " ") || padded.contains(" " + cuisine + " ")) cuisines.add(cuisine);
        });
        boolean dessert = words.contains("trang mieng") || words.contains("dessert");
        boolean fruit = words.contains("trai cay") || words.contains("hoa qua") || words.contains("fruit");
        boolean meal = !dessert && !fruit && !DRINK.matcher(words).find() && !words.contains("uong")
                && (words.contains("moi nguoi mot phan") || words.contains("mon chinh")
                    || words.contains("moi nguoi mot suat") || words.contains("main course"));
        return new DishRequest(name, families, restaurant, dessert, fruit, meal,
                padded.contains(" sup ") || padded.contains(" soup "), Set.copyOf(cuisines));
    }

    boolean matchesCuisine(MenuItem item, Restaurant shop) {
        if (cuisines.isEmpty()) return true;
        String type = item.getMetadata() == null ? null : item.getMetadata().getCuisineType();
        if (type == null || type.isBlank()) type = shop.getCuisineType();
        if (type == null) return false;
        String normalized = type.toLowerCase(Locale.ROOT);
        return cuisines.stream().anyMatch(c -> normalized.equals(c) || normalized.startsWith(c + " "));
    }

    boolean matches(String normalizedName) {
        if (meal && (DRINK.matcher(normalizedName).find() || DESSERT.matcher(normalizedName).find())) return false;
        if (soup && !SOUP.matcher(normalizedName).find()) return false;
        if (dessert && !DESSERT.matcher(normalizedName).find()) return false;
        if (fruit && !FRUIT.matcher(normalizedName).find()) return false;
        String padded = " " + normalizedName + " ";
        if (!exact.isBlank() && !padded.contains(" " + exact + " ")) return false;
        if (families.isEmpty()) return true;
        return FAMILY.matcher(normalizedName).results().anyMatch(m -> families.contains(m.group()));
    }
}
