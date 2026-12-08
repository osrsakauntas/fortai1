package lt.eldoria.fronts;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;

@Getter
@AllArgsConstructor
public enum FrontType {
    KALVYSTES("kalvystes", "Kalvystės fortas", "Geležies tvirtovė", "Kalvis Borgrim", "WEAPONSMITH", "ANVIL", "IRON_INGOT", 64, 24),
    UOSTO("uosto", "Uosto fortas", "Karališkasis uostas", "Uosto prižiūrėtojas Valdor", "FISHERMAN", "FISHING_ROD", "COD", 64, 24),
    MAGIJOS("magijos", "Magijos fortas", "Magijos akademija", "Archmage Eldric", "LIBRARIAN", "ENCHANTED_BOOK", "ENCHANTED_BOOK", 10, 96);

    private final String id;
    private final String display;
    private final String place;
    private final String npc;
    private final String profession;
    private final String icon;
    private final String contractMaterial;
    private final int contractAmount;
    private final int contractReward;

    public static FrontType find(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace(" fortas", "").trim();
        return Arrays.stream(values()).filter(f -> f.id.equals(normalized)).findFirst().orElse(null);
    }
}