package lt.eldoria.fronts;

import com.cryptomorin.xseries.XMaterial;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class Catalog {
    private static EldoriaFronts plugin;
    private Catalog() {}

    public static void initialize(EldoriaFronts instance) {
        plugin = instance;
        if (plugin.getConfig().getInt("forts-layout-version") < 1) {
            java.io.File source = new java.io.File(plugin.getDataFolder(), "config.yml");
            try {
                java.nio.file.Files.copy(source.toPath(), new java.io.File(plugin.getDataFolder(),
                        "config-before-forts-" + System.currentTimeMillis() + ".yml").toPath());
            } catch (java.io.IOException exception) {
                throw new IllegalStateException("Nepavyko sukurti fortų konfigūracijos kopijos", exception);
            }
            copyShop("enchantu", "magijos");
            copyShop("alchemijos", "magijos");
            copyShop("prekybos", "uosto");
            ConfigurationSection mines = plugin.getConfig().getConfigurationSection("shops.kasyklu");
            if (mines != null) for (String id : List.of("mythic", "ancient")) {
                if (mines.contains(id) && !plugin.getConfig().contains("shops.kalvystes." + id))
                    plugin.getConfig().set("shops.kalvystes." + id, mines.get(id));
            }
            for (String key : List.of("prefix", "title", "npc-denied")) {
                String value = plugin.getConfig().getString(key);
                if (value != null) plugin.getConfig().set(key, value.replace("Frontai", "Fortai")
                        .replace("frontai", "fortai").replace("frontą", "fortą").replace("frontų", "fortų")
                        .replace("fronto", "forto").replace("fronte", "forte"));
            }
            plugin.getConfig().set("forts-layout-version", 1);
            plugin.saveConfig();
        }
        if (plugin.getConfig().isSet("economy-version") && plugin.getConfig().getInt("economy-version") >= 2) return;
        java.io.File file = new java.io.File(plugin.getDataFolder(), "config.yml");
        try {
            java.nio.file.Files.copy(file.toPath(), new java.io.File(plugin.getDataFolder(),
                    "config-before-emeralds-" + System.currentTimeMillis() + ".yml").toPath());
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Nepavyko sukurti senos ekonomikos atsarginės kopijos", exception);
        }
        for (FrontType type : FrontType.values()) {
            for (Product product : defaults(type)) plugin.getConfig().set(path(type, product.getId()) + ".price", null);
            ConfigurationSection section = plugin.getConfig().getConfigurationSection("shops." + type.getId());
            if (section != null) for (String id : section.getKeys(false)) {
                ConfigurationSection entry = section.getConfigurationSection(id);
                if (entry != null && entry.getBoolean("custom")) {
                    double price = Math.max(1, Math.min(1152, Math.ceil(entry.getDouble("price", 100) / 100.0)));
                    entry.set("price", price);
                }
            }
        }
        plugin.getConfig().set("shops.kasyklu.emeralds", null);
        plugin.getConfig().set("economy-version", 2);
        plugin.saveConfig();
        plugin.getLogger().info("Fortų kainos perbalansuotos smaragdams. Seno config.yml kopija išsaugota.");
    }

    private static void copyShop(String from, String to) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("shops." + from);
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            String target = "shops." + to + "." + id;
            if (!plugin.getConfig().contains(target)) plugin.getConfig().set(target, section.get(id));
        }
    }

    public static String path(FrontType type, String id) { return "shops." + type.getId() + "." + id; }

    public static List<Product> products(FrontType type) {
        return entries(type).stream().filter(product -> plugin.getConfig().getBoolean(path(type, product.getId()) + ".enabled", true)).toList();
    }

    public static List<Product> entries(FrontType type) {
        List<Product> result = new ArrayList<>();
        for (Product product : defaults(type)) {
            if (!plugin.getConfig().getBoolean(path(type, product.getId()) + ".deleted"))
                result.add(configured(type, product));
        }
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("shops." + type.getId());
        if (section != null) for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (entry == null || entry.getBoolean("deleted") || !entry.getBoolean("custom") || !entry.isItemStack("item")
                    || result.stream().anyMatch(product -> product.getId().equals(id))) continue;
            ItemStack item = entry.getItemStack("item");
            if (item == null || item.getType().isAir()) continue;
            String name = item.hasItemMeta() && item.getItemMeta().hasDisplayName() ? item.getItemMeta().getDisplayName() : item.getType().name();
            result.add(configured(type, new Product(id, name, XMaterial.matchXMaterial(item.getType()).name(),
                    item.getAmount(), 1, false, "", "Administratoriaus pridėta prekė.")));
        }
        return result;
    }

    private static Product configured(FrontType type, Product product) {
        String path = path(type, product.getId());
        ItemStack item = plugin.getConfig().getItemStack(path + ".item");
        String material = item == null || item.getType().isAir() ? product.getMaterial() : XMaterial.matchXMaterial(item.getType()).name();
        String kind = item == null ? product.getKind() : "";
        int maxStack = item == null || item.getType().isAir() ? Text.material(material).getMaxStackSize() : item.getMaxStackSize();
        return new Product(product.getId(), plugin.getConfig().getString(path + ".name", product.getName()), material,
                Math.max(1, Math.min(maxStack, plugin.getConfig().getInt(path + ".amount", product.getAmount()))), product.getDefaultPrice(),
                plugin.getConfig().getBoolean(path + ".sell", product.isSell()), kind,
                plugin.getConfig().getString(path + ".description", product.getDescription()));
    }

    public static ItemStack template(Product product) {
        for (FrontType type : FrontType.values()) {
            String path = path(type, product.getId());
            if (defaults(type).stream().noneMatch(entry -> entry.getId().equals(product.getId()))
                    && !plugin.getConfig().getBoolean(path + ".custom")) continue;
            ItemStack item = plugin.getConfig().getItemStack(path + ".item");
            if (item != null && !item.getType().isAir()) {
                ItemStack copy = item.clone();
                copy.setAmount(product.getAmount());
                return copy;
            }
        }
        return null;
    }

    private static List<Product> defaults(FrontType type) {
        return switch (type) {
            case MAGIJOS -> List.of(
                    new Product("lifesteal", "Lifesteal I", "ENCHANTED_BOOK", 1, 144, false, "book_lifesteal", "20% tikimybė atgauti 1 gyvybės tašką smūgiuojant."),
                    new Product("thunder", "Thunder I", "ENCHANTED_BOOK", 1, 216, false, "book_thunder", "10% tikimybė smogti žaibu ir pridėti 3 žalą."),
                    new Product("berserk", "Berserk I", "ENCHANTED_BOOK", 1, 288, false, "book_berserk", "+20% žalos, kai lieka ne daugiau kaip 30% gyvybių."),
                    new Product("vampire", "Vampire II", "ENCHANTED_BOOK", 1, 432, false, "book_vampire", "15% tikimybė atgauti 2 gyvybės taškus."),
                    new Product("phoenix", "Phoenix I", "ENCHANTED_BOOK", 1, 720, false, "book_phoenix", "Šarvams: išgelbsti nuo mirtino smūgio kas 30 min."),
                    new Product("titan", "Titan Slayer I", "ENCHANTED_BOOK", 1, 1152, false, "book_titan", "+25% žalos prieš žaidėjus ir bosus."),
                    new Product("healing", "Healing Potion", "POTION", 1, 24, false, "potion_healing", "Atkuria gyvybes: Instant Health II."),
                    new Product("swiftness", "Swiftness Potion", "POTION", 1, 32, false, "potion_swiftness", "Speed II, 3 minutės."),
                    new Product("resistance", "Resistance Potion", "POTION", 1, 64, false, "potion_resistance", "Resistance I, 3 minutės."),
                    new Product("regeneration", "Regeneration Potion", "POTION", 1, 80, false, "potion_regeneration", "Regeneration II, 45 sekundės."),
                    new Product("essence", "Alchemist Essence", "DRAGON_BREATH", 1, 108, false, "essence", "Išskirtinis ingredientas: Strength I ir Speed I, 5 min."),
                    new Product("elixir", "Royal Elixir", "HONEY_BOTTLE", 1, 288, false, "elixir", "Strength II, Resistance I ir Regeneration I, 2 min."));
            case KALVYSTES -> List.of(
                    new Product("repair", "Repair Crystal", "AMETHYST_SHARD", 1, 64, false, "repair", "Visiškai pataiso daiktą kitoje rankoje."),
                    new Product("polish", "Weapon Polish", "BLAZE_POWDER", 1, 108, false, "polish", "Ginklui kitoje rankoje: +2 žalos 15 minučių."),
                    new Product("reinforcement", "Armor Reinforcement", "IRON_NUGGET", 1, 144, false, "reinforcement", "Šarvui kitoje rankoje: -8% žalos 15 minučių."),
                    new Product("upgrade", "Legendary Upgrade Stone", "NETHER_STAR", 1, 864, false, "upgrade", "Nuolatinis patobulinimas; reikia Mythic Ore ir Ancient Crystal."),
                    new Product("protection", "Rune of Protection", "PRISMARINE_SHARD", 1, 432, false, "protection", "Apsaugo daiktą kitoje rankoje nuo vieno sulūžimo."),
                    new Product("mythic", "Mythic Ore", "RAW_GOLD", 1, 432, false, "mythic", "Išskirtinė rūda Legendary Upgrade Stone patobulinimui."),
                    new Product("ancient", "Ancient Crystal", "ECHO_SHARD", 1, 720, false, "ancient", "Išskirtinis kristalas legendiniam patobulinimui."));
            case UOSTO -> List.of(
                    new Product("sell_cod", "Parduoti 32 menkes", "COD", 32, 4, true, "", "Uostas superka paprastas žuvis."),
                    new Product("sell_salmon", "Parduoti 32 lašišas", "SALMON", 32, 6, true, "", "Uostas superka paprastas lašišas."),
                    new Product("sea_rations", "Jūreivio davinys", "COOKED_COD", 32, 16, false, "", "Maistas ilgai kelionei."),
                    new Product("supply", "Rasės arsenalo dėžė", "CHEST", 1, 144, false, "supply", "Reikia valdyti visus tris fortus. Atidarius gaunami rasės resursai."),
                    new Product("contract", "Prekybininko kontraktas", "PAPER", 1, 16, false, "contract", "Kitam rasės tiekimo kontraktui: +25% fondo atlygio."));
        };
    }

    public static Product kind(String kind) {
        for (FrontType type : FrontType.values()) {
            for (Product product : defaults(type)) if (product.getKind().equals(kind)) return product;
        }
        return null;
    }
}