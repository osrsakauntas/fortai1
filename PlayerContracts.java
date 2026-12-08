package lt.eldoria.fronts;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public final class PlayerContracts implements Listener {
    @Getter
    @AllArgsConstructor
    public enum Difficulty {
        EASY("Lengvas", 130, 6),
        MEDIUM("Vidutinis", 390, 16),
        HARD("Sunkus", 975, 36);

        private final String display;
        private final int xp;
        private final int emeralds;
    }

    @Getter
    @AllArgsConstructor
    public static final class Offer {
        private final String id;
        private final String name;
        private final FrontType type;
        private final String profession;
        private final Difficulty difficulty;
        private final String target;
        private final int reward;
        private final int xp;

        public List<ItemStack> supplies() {
            List<ItemStack> result = new ArrayList<>();
            for (String entry : target.split(",")) {
                String[] parts = entry.split(":");
                ItemStack item = Text.material(parts[0]);
                item.setAmount(Integer.parseInt(parts[1]));
                result.add(item);
            }
            return result;
        }
    }

    @Getter
    private static final class Progress {
        private final String cycle;
        private final Set<String> claimed = new HashSet<>();

        private Progress(String cycle) { this.cycle = cycle; }
    }

    private final EldoriaFronts plugin;
    private final File file;
    private final Map<UUID, Progress> players = new HashMap<>();
    private final Set<UUID> submitting = new HashSet<>();
    private boolean dirty;

    public PlayerContracts(EldoriaFronts plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "player-contracts.yml");
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = data.getConfigurationSection("players");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (entry == null) continue;
            try {
                Progress progress = new Progress(entry.getString("cycle", ""));
                progress.getClaimed().addAll(entry.getStringList("claimed"));
                players.put(UUID.fromString(id), progress);
            } catch (IllegalArgumentException ignored) { }
        }
    }

    public String cycle() {
        return "professions-v1:" + plugin.getFronts().contractSeconds() + ":" + plugin.getFronts().contractWindow();
    }

    private Progress state(Player player) {
        Progress current = players.get(player.getUniqueId());
        if (current == null || !current.getCycle().equals(cycle())) {
            current = new Progress(cycle());
            players.put(player.getUniqueId(), current);
            dirty = true;
        }
        return current;
    }

    public List<Offer> offers(Player player, FrontType type) {
        if (!plugin.getFronts().owns(player, plugin.getFronts().get(type))) return List.of();
        Progress progress = state(player);
        List<Offer> result = new ArrayList<>();
        int scale = 4 + (int) Math.floorMod(plugin.getFronts().contractWindow(), 3L);
        for (String profession : plugin.getRaces().selectedProfessions(player)) {
            List<String> recipes = recipes(type, profession);
            if (recipes.isEmpty()) continue;
            // Stable personal draws prevent menu reopening or restarts from rerolling contracts.
            Random random = new Random(player.getUniqueId().getMostSignificantBits()
                    ^ player.getUniqueId().getLeastSignificantBits() ^ ((long) cycle().hashCode() << 32)
                    ^ ((long) type.getId().hashCode() << 16) ^ profession.hashCode());
            for (Difficulty difficulty : Difficulty.values()) {
                List<Integer> choices = new ArrayList<>();
                for (int i = difficulty.ordinal(); i < recipes.size(); i += Difficulty.values().length) choices.add(i);
                String[] recipe = recipes.get(choices.get(random.nextInt(choices.size()))).split("\\|", 2);
                String id = type.getId() + "_" + profession.toLowerCase(Locale.ROOT) + "_" + difficulty.name().toLowerCase(Locale.ROOT);
                if (progress.getClaimed().contains(id)) continue;
                List<String> ingredients = new ArrayList<>();
                for (String entry : recipe[1].split(",")) {
                    String[] parts = entry.split(":");
                    ingredients.add(parts[0] + ":" + ((Integer.parseInt(parts[1]) * scale + 3) / 4));
                }
                result.add(new Offer(id, recipe[0], type, profession, difficulty, String.join(",", ingredients),
                        difficulty.getEmeralds() * scale / 4, difficulty.getXp() * scale / 4));
            }
        }
        return result;
    }

    public boolean claimed(Player player, Offer offer) { return state(player).getClaimed().contains(offer.getId()); }

    public long reward(Player player, Offer offer) {
        return Math.round(offer.getReward() * (1 + plugin.getFronts().bonus(plugin.getRaces().race(player))));
    }

    public List<String> description(Player player, Offer offer) {
        List<String> lines = new ArrayList<>(List.of("&8&m────────────────────────", "&8PROFESIJOS KONTRAKTAS", "",
                "&7Fortas: &f" + offer.getType().getDisplay(),
                "&7Profesija: &f" + RaceBridge.professionName(offer.getProfession()),
                "&7Sunkumas: &f" + offer.getDifficulty().getDisplay(), "", "&dPristatyk NPC"));
        for (ItemStack item : offer.supplies())
            lines.add("&7" + item.getType().name() + ": &f" + Math.min(item.getAmount(), Text.count(player, item, true)) + " &8/ &f" + item.getAmount());
        lines.addAll(List.of("&7Priimami ir modifikuoti daiktai, nepaisant būklės.", "", "&dAtlygis",
                "&7Smaragdai: &f" + reward(player, offer),
                "&7" + RaceBridge.professionName(offer.getProfession()) + " XP: &f+" + offer.getXp(),
                "&7Pasiekus maksimalų profesijos lygį XP nebeduodami.", "",
                "&7Būsena: &f" + (claimed(player, offer) ? "Atlygis atsiimtas" : "Aktyvus"),
                "&7Atnaujinimas po: &f" + Text.time(plugin.getFronts().nextContractSeconds()), "",
                "&7NPC: &f" + offer.getType().getNpc(),
                "&d» &fSpustelk pristatyti prie šio NPC", "&8&m────────────────────────"));
        return lines;
    }

    public void submit(Player player, Front front, String id, String expectedCycle) {
        if (!cycle().equals(expectedCycle)) { Text.send(plugin, player, "&7Kontraktai atsinaujino. Atidaryk lentelę iš naujo."); return; }
        if (!plugin.getFronts().access(player, front)) { plugin.getFronts().denied(player); return; }
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) {
            Text.send(plugin, player, "&d! &7Kontraktai vykdomi tik išlikimo arba nuotykių režimu.");
            return;
        }
        Progress progress = state(player);
        if (progress.getClaimed().contains(id)) { Text.send(plugin, player, "&7Šį kontraktą jau įvykdei šiame cikle."); return; }
        Offer offer = offers(player, front.getType()).stream().filter(value -> value.getId().equals(id)).findFirst().orElse(null);
        if (offer == null) { Text.send(plugin, player, "&d! &7Šis kontraktas nepriklauso tavo pasirinktai profesijai arba fortas prarastas."); return; }
        if (!submitting.add(player.getUniqueId())) return;
        try {
            ItemStack[] before = player.getInventory().getStorageContents();
            for (int i = 0; i < before.length; i++) if (before[i] != null) before[i] = before[i].clone();
            if (!Text.deliverForCoins(player, offer.supplies(), reward(player, offer))) {
                Text.send(plugin, player, "&d! &7Trūksta pristatomų daiktų arba vietos atlygiui. Daiktai nepaimti.");
                return;
            }
            progress.getClaimed().add(id);
            RaceBridge.XpResult xp = plugin.getRaces().awardProfessionXp(player, offer.getProfession(), offer.getXp());
            if (xp == RaceBridge.XpResult.FAILED) {
                player.getInventory().setStorageContents(before);
                progress.getClaimed().remove(id);
                Text.send(plugin, player, "&d! &7Profesijos XP nebuvo priimti. Pristatymas atšauktas, daiktai grąžinti.");
                return;
            }
            dirty = true;
            save();
            plugin.getRaces().saveProfessions(player);
            Text.send(plugin, player, "&d✓ &f" + offer.getName() + " &7įvykdytas. Gavai &f" + reward(player, offer) + " smaragdų &7ir "
                    + (xp == RaceBridge.XpResult.GRANTED ? "&f" + offer.getXp() + " " + RaceBridge.professionName(offer.getProfession()) + " XP&7." : "&7pasiekei maksimalų profesijos lygį — XP nebeduodami."));
        } finally {
            submitting.remove(player.getUniqueId());
        }
    }

    public void save() {
        if (!dirty) return;
        YamlConfiguration data = new YamlConfiguration();
        for (Map.Entry<UUID, Progress> entry : players.entrySet()) {
            String path = "players." + entry.getKey() + ".";
            data.set(path + "cycle", entry.getValue().getCycle());
            data.set(path + "claimed", new ArrayList<>(entry.getValue().getClaimed()));
        }
        try { data.save(file); dirty = false; }
        catch (IOException exception) { plugin.getLogger().severe("Nepavyko išsaugoti žaidėjų kontraktų: " + exception.getMessage()); }
    }

    private List<String> recipes(FrontType type, String profession) {
        return switch (profession) {
            case "BAKER" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Kalvių pusryčiai|BREAD:32", "Karštos pamainos pietūs|BAKED_POTATO:64,BREAD:32", "Kalvės šventė|CAKE:4,PUMPKIN_PIE:32,COOKIE:64",
                        "Pameistrių sausainiai|COOKIE:64", "Sargybos pyragai|PUMPKIN_PIE:32,COOKIE:64", "Kalvių gildijos pokylis|CAKE:6,BREAD:128,BAKED_POTATO:128",
                        "Krosnių prižiūrėtojų užkandis|BAKED_POTATO:48", "Naktinės pamainos kepiniai|BREAD:64,COOKIE:96", "Tvirtovės kepyklos atsargos|BREAD:192,PUMPKIN_PIE:48,COOKIE:128");
                case UOSTO -> List.of(
                        "Jūreivių duona|BREAD:48", "Laivo sausainių atsargos|COOKIE:128,PUMPKIN_PIE:16", "Kapitono vaišės|CAKE:6,PUMPKIN_PIE:32,BREAD:64",
                        "Dokų darbininkų pusryčiai|BAKED_POTATO:48", "Kelionės kepinių krepšiai|BREAD:96,COOKIE:64", "Prekybos laivyno maisto siunta|BREAD:256,PUMPKIN_PIE:48",
                        "Uosto arbatinės užsakymas|COOKIE:96", "Laivadirbių pietūs|BAKED_POTATO:128,BREAD:32", "Admirolo priėmimo desertai|CAKE:8,COOKIE:192,PUMPKIN_PIE:32");
                case MAGIJOS -> List.of(
                        "Akademijos užkandžiai|COOKIE:64", "Mokinių pietūs|PUMPKIN_PIE:32,BREAD:32", "Magų pokylis|CAKE:8,COOKIE:128,PUMPKIN_PIE:16",
                        "Bibliotekininko duona|BREAD:32", "Egzaminų savaitės kepiniai|COOKIE:128,BAKED_POTATO:64", "Akademijos jubiliejaus tortai|CAKE:10,BREAD:128",
                        "Alchemikų pusryčiai|BAKED_POTATO:48", "Burtininkų tarybos desertai|CAKE:3,COOKIE:96", "Ritualo dalyvių vaišės|PUMPKIN_PIE:64,BREAD:128,COOKIE:128");
            };
            case "FARMER" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Kalvės daržovės|POTATO:64,CARROT:32", "Darbininkų derlius|WHEAT:128,POTATO:128", "Tvirtovės aruodai|WHEAT:256,CARROT:128,BEETROOT:128",
                        "Kalvės javų maišas|WHEAT:64", "Kalvių valgyklos daržovės|BEETROOT:128,CARROT:96", "Apgulties grūdų rezervas|WHEAT:384,POTATO:256",
                        "Sargybos moliūgai|PUMPKIN:32", "Forto daržo sėja|WHEAT_SEEDS:128,BEETROOT_SEEDS:64", "Žiemos daržovių atsargos|CARROT:256,POTATO:256,PUMPKIN:64");
                case UOSTO -> List.of(
                        "Uosto vaisiai|MELON_SLICE:128", "Eksporto daržovės|CARROT:128,POTATO:128", "Karališkas derliaus laivas|PUMPKIN:128,WHEAT:256,BEETROOT:128",
                        "Prieplaukos morkos|CARROT:64", "Jūreivių vaisių krovinys|MELON_SLICE:256,PUMPKIN:48", "Tolimųjų reisų derlius|POTATO:384,CARROT:256",
                        "Uosto cukranendrių ryšulys|SUGAR_CANE:64", "Salų ūkių sėklos|WHEAT_SEEDS:128,MELON_SEEDS:64,PUMPKIN_SEEDS:64", "Didžioji eksporto siunta|WHEAT:256,SUGAR_CANE:256,MELON_SLICE:384");
                case MAGIJOS -> List.of(
                        "Akademijos sodas|SUGAR_CANE:64", "Magų daržas|BEETROOT:128,PUMPKIN:32", "Botanikos kolekcija|SUGAR_CANE:256,CACTUS:128,MELON_SLICE:256",
                        "Šiltnamio burokėliai|BEETROOT:64", "Tyrimų šiltnamio augalai|CACTUS:96,SUGAR_CANE:128", "Didžiojo sodo derlius|WHEAT:256,BEETROOT:256,PUMPKIN:96",
                        "Magų moliūgų lysvė|PUMPKIN:32", "Botanikos pamokos sėklos|WHEAT_SEEDS:128,PUMPKIN_SEEDS:64,BEETROOT_SEEDS:64", "Akademijos žiemos rūsys|POTATO:256,CARROT:256,MELON_SLICE:256");
            };
            case "BLACKSMITH" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Naujos kalvės žirklės|SHEARS:4", "Sargybos ginklai|IRON_SWORD:4,SHIELD:4", "Tvirtovės šarvuotė|IRON_CHESTPLATE:4,IRON_HELMET:4,ANVIL:2",
                        "Pameistrių metalo ruošiniai|IRON_INGOT:32", "Kalnakasių įrankiai|IRON_PICKAXE:6,IRON_SHOVEL:4", "Sunkiosios sargybos apranga|IRON_CHESTPLATE:6,IRON_LEGGINGS:6,SHIELD:6",
                        "Kalvės langų grotos|IRON_BARS:64", "Miškininkų kirviai|IRON_AXE:6,SHEARS:4", "Tvirtovės dirbtuvių atkūrimas|ANVIL:4,IRON_BLOCK:16,IRON_PICKAXE:6");
                case UOSTO -> List.of(
                        "Laivų tvirtinimai|IRON_BARS:64", "Uosto remonto įrankiai|IRON_AXE:4,IRON_PICKAXE:4", "Admirolo užsakymas|ANVIL:2,IRON_BARS:192,SHIELD:6",
                        "Dokų geležies siunta|IRON_INGOT:32", "Pakrantės patrulio ginklai|IRON_SWORD:6,SHIELD:4", "Laivyno šarvų užsakymas|IRON_CHESTPLATE:6,IRON_HELMET:6,IRON_BOOTS:6",
                        "Žvejų žirklės|SHEARS:4", "Laivadirbių atsarginiai kirviai|IRON_AXE:8,IRON_INGOT:32", "Uosto remonto dirbtuvė|ANVIL:4,IRON_BLOCK:12,IRON_BARS:256");
                case MAGIJOS -> List.of(
                        "Laboratorijos metalas|IRON_INGOT:32", "Magų apsaugos įranga|IRON_HELMET:4,SHIELD:4", "Ritualinės kalvystės siunta|GOLDEN_CHESTPLATE:4,IRON_CHESTPLATE:4,ANVIL:2",
                        "Ritualų aukso ruošiniai|GOLD_INGOT:16", "Akademijos sargybos kardai|IRON_SWORD:6,IRON_HELMET:4", "Auksinės ritualų aprangos komplektai|GOLDEN_CHESTPLATE:6,GOLDEN_HELMET:6,GOLDEN_BOOTS:6",
                        "Šiltnamio įrankiai|IRON_HOE:4", "Magijos bokšto apsauginės grotos|IRON_BARS:192,IRON_DOOR:8", "Akademijos kalvės įrengimas|ANVIL:4,GOLD_BLOCK:8,IRON_BLOCK:12");
            };
            case "ENCHANTER" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Ginklų runų pagrindai|LAPIS_LAZULI:64,BOOK:8", "Kalvės runų archyvas|BOOKSHELF:12,LAPIS_LAZULI:128", "Karališkų runų dirbtuvė|ENCHANTING_TABLE:2,BOOKSHELF:24,LAPIS_LAZULI:192",
                        "Runų brėžinių popierius|PAPER:96", "Kalvių kristaliniai antspaudai|AMETHYST_SHARD:96,LAPIS_LAZULI:96", "Tvirtovės apsauginių kerų centras|ENCHANTING_TABLE:3,OBSIDIAN:64,BOOK:64",
                        "Pameistrių runų sąsiuviniai|BOOK:16", "Šarvų kerėjimo lentynos|BOOKSHELF:16,BOOK:24", "Gildijos runų kolekcija|BOOKSHELF:32,AMETHYST_SHARD:192,ENDER_PEARL:32");
                case UOSTO -> List.of(
                        "Navigacijos užrašai|PAPER:64,LAPIS_LAZULI:32", "Jūrinių kerų bibliotekėlė|BOOK:32,AMETHYST_SHARD:64", "Admirolo kerų archyvas|BOOKSHELF:24,ENCHANTING_TABLE:2,ENDER_PEARL:32",
                        "Švyturio runų kristalai|LAPIS_LAZULI:64", "Jūrlapių kerų archyvas|PAPER:192,BOOK:32", "Laivyno kerėjimo kambarys|ENCHANTING_TABLE:3,BOOKSHELF:32,OBSIDIAN:48",
                        "Kapitono burtų užrašai|BOOK:16", "Navigacijos kristalų siunta|AMETHYST_SHARD:128,LAPIS_LAZULI:64", "Vandenyno runų tyrimas|ENDER_PEARL:48,AMETHYST_SHARD:192,BOOK:64");
                case MAGIJOS -> List.of(
                        "Mokinių kerų knygos|BOOK:16,LAPIS_LAZULI:32", "Akademijos biblioteka|BOOKSHELF:16,AMETHYST_SHARD:64", "Didžiojo žynio ritualas|ENCHANTING_TABLE:3,BOOKSHELF:24,LAPIS_LAZULI:256",
                        "Paskaitų pergamentai|PAPER:96", "Kristalomantijos pamoka|AMETHYST_SHARD:128,BOOK:24", "Akademijos naujasis sparnas|BOOKSHELF:48,ENCHANTING_TABLE:3,BOOK:64",
                        "Mokinių lazurito atsargos|LAPIS_LAZULI:64", "Portalų kerų užrašai|OBSIDIAN:32,ENDER_PEARL:16,BOOK:24", "Archmago kristalų ritualas|AMETHYST_SHARD:256,ENDER_PEARL:48,LAPIS_LAZULI:192");
            };
            case "ALCHEMIST" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Kalvių laboratorijos indai|GLASS_BOTTLE:32,NETHER_WART:32", "Atsparumo reagentai|MAGMA_CREAM:32,REDSTONE:64", "Tvirtovės eliksyrų atsargos|BLAZE_POWDER:64,GHAST_TEAR:16,MAGMA_CREAM:64",
                        "Krosnių laboratorijos cukrus|SUGAR:64", "Darbininkų žvalumo reagentai|RABBIT_FOOT:8,SUGAR:96,NETHER_WART:64", "Apgulties laboratorijos komplektas|BREWING_STAND:6,BLAZE_POWDER:96,NETHER_WART:128",
                        "Kalvių mišinių pagrindas|REDSTONE:64", "Ugnies tyrimų reagentai|MAGMA_CREAM:48,BLAZE_POWDER:32", "Meistro gydomųjų mišinių siunta|GLISTERING_MELON_SLICE:96,GHAST_TEAR:16,GLOWSTONE_DUST:128");
                case UOSTO -> List.of(
                        "Jūrininkų reagentai|SUGAR:64,GLASS_BOTTLE:32", "Povandeninė ekspedicija|PUFFERFISH:16,NETHER_WART:64", "Giliavandenė laboratorija|PUFFERFISH:32,BLAZE_POWDER:64,GHAST_TEAR:16",
                        "Laivo vaistinėlės buteliukai|GLASS_BOTTLE:64", "Naktinio budėjimo reagentai|GOLDEN_CARROT:32,REDSTONE:64", "Ekspedicijos laboratorija|BREWING_STAND:6,PUFFERFISH:32,NETHER_WART:128",
                        "Prieplaukos grybeliai|BROWN_MUSHROOM:64", "Jūrinės laboratorijos mišiniai|FERMENTED_SPIDER_EYE:32,SUGAR:96", "Tolimųjų kelionių eliksyrų atsargos|GHAST_TEAR:24,GLISTERING_MELON_SLICE:64,BLAZE_POWDER:64");
                case MAGIJOS -> List.of(
                        "Pirmasis laboratorijos užsakymas|NETHER_WART:64,GLASS_BOTTLE:32", "Pavojingi mišiniai|FERMENTED_SPIDER_EYE:32,GLOWSTONE_DUST:64", "Archmago reagentai|GHAST_TEAR:24,BLAZE_POWDER:64,GLISTERING_MELON_SLICE:64",
                        "Mokinių stikliniai indai|GLASS_BOTTLE:64", "Pažangiosios alchemijos pamoka|MAGMA_CREAM:32,GOLDEN_CARROT:32,NETHER_WART:64", "Akademijos laboratorijų įrengimas|BREWING_STAND:8,BLAZE_POWDER:96,GLASS_BOTTLE:128",
                        "Pradinių mišinių cukrus|SUGAR:96", "Švytinčių eliksyrų reagentai|GLOWSTONE_DUST:128,REDSTONE:96", "Didysis transmutacijos tyrimas|GHAST_TEAR:32,RABBIT_FOOT:24,FERMENTED_SPIDER_EYE:64");
            };
            case "MERCHANT" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Kalvės siuntos pakuotė|CHEST:16,PAPER:32", "Prekybos kelio priemonės|COMPASS:8,CHEST:32", "Didžioji kalvių mugė|CHEST:64,COMPASS:16,CLOCK:8",
                        "Gildijos sąskaitų popierius|PAPER:96", "Kalvių prekių saugykla|BARREL:32,ITEM_FRAME:16", "Tvirtovės prekybos karavanas|CHEST:64,BARREL:48,MAP:16",
                        "Dirbtuvių prekių žymėjimas|ITEM_FRAME:16", "Karavano kelionės planai|MAP:8,COMPASS:8,BOOK:16", "Karališkos mugės įrengimas|BARREL:64,ITEM_FRAME:48,CLOCK:12");
                case UOSTO -> List.of(
                        "Uosto sandėlio atsargos|BARREL:16,PAPER:64", "Laivybos dokumentai|MAP:8,COMPASS:8", "Karališkasis prekybos laivynas|BARREL:64,MAP:16,CLOCK:8",
                        "Krovinių dėžės|CHEST:16", "Dokų sandėlių žymėjimas|ITEM_FRAME:32,PAPER:128", "Tolimųjų reisų prekybos siunta|CHEST:64,COMPASS:16,BOOK:64",
                        "Uosto apskaitos knygos|BOOK:16", "Prekybos laivo inventorius|BARREL:32,CLOCK:6", "Didysis uosto turgus|BARREL:96,ITEM_FRAME:48,MAP:16");
                case MAGIJOS -> List.of(
                        "Akademijos siuntų pakuotė|CHEST:16,BOOK:8", "Retų prekių katalogas|BOOK:32,COMPASS:8", "Karališkas akademijos aprūpinimas|BOOK:64,CLOCK:12,CHEST:48",
                        "Magijos prekių etiketės|PAPER:96", "Reagentų sandėlio tara|BARREL:32,ITEM_FRAME:16", "Magiškų prekių paroda|ITEM_FRAME:64,CHEST:64,CLOCK:12",
                        "Akademijos saugyklos statinės|BARREL:16", "Tyrėjų ekspedicijos priemonės|MAP:8,COMPASS:8,CHEST:16", "Tarptautinis magų suvažiavimas|BOOK:96,MAP:16,BARREL:64");
            };
            case "SHEPHERD" -> switch (type) {
                case KALVYSTES -> List.of(
                        "Šilti kalvių apdarai|WHITE_WOOL:48", "Kalvės odinės prijuostės|LEATHER:64,WHITE_WOOL:64", "Žiemos sargybos apranga|LEATHER_CHESTPLATE:8,WHITE_WOOL:192,LEATHER:64",
                        "Kalvių pirštinių oda|LEATHER:32", "Sargybos odiniai batai|LEATHER_BOOTS:8,LEATHER_HELMET:8", "Tvirtovės kareivinių patalynė|WHITE_BED:16,WHITE_WOOL:192",
                        "Sargybos raštinės plunksnos|FEATHER:64", "Dirbtuvių vilnoniai kilimai|WHITE_CARPET:128,WHITE_WOOL:64", "Žiemos karavano apranga|LEATHER_CHESTPLATE:8,LEATHER_LEGGINGS:8,LEATHER_BOOTS:8,LEATHER:64");
                case UOSTO -> List.of(
                        "Laivų burių vilna|WHITE_WOOL:64", "Jūreivių odinės atsargos|LEATHER:64,FEATHER:128", "Karališkojo laivyno burės|WHITE_WOOL:256,LEATHER:128,FEATHER:128",
                        "Laivo žurnalo plunksnos|FEATHER:96", "Jūreivių miegamosios vietos|WHITE_BED:6,WHITE_WOOL:64", "Ekspedicijos odiniai komplektai|LEATHER_CHESTPLATE:8,LEATHER_LEGGINGS:8,LEATHER_BOOTS:8",
                        "Dokų diržų žaliava|LEATHER:32", "Kapitono kajutės kilimai|WHITE_CARPET:128,LEATHER:48", "Laivyno kajučių įrengimas|WHITE_BED:16,WHITE_CARPET:192,WHITE_WOOL:128");
                case MAGIJOS -> List.of(
                        "Magų apsiaustų žaliava|WHITE_WOOL:32,LEATHER:16", "Mokinių rašymo plunksnos|FEATHER:128,LEATHER:64", "Akademijos aprangos užsakymas|LEATHER_CHESTPLATE:8,LEATHER:128,WHITE_WOOL:128",
                        "Raštininkų plunksnų ryšuliai|FEATHER:96", "Mokinių bendrabučio patalynė|WHITE_BED:6,WHITE_WOOL:64", "Didžiosios bibliotekos įrišimai|LEATHER:192,FEATHER:256,WHITE_WOOL:128",
                        "Laboratorijos odiniai diržai|LEATHER:32", "Magų salės kilimai|WHITE_CARPET:128,WHITE_WOOL:64", "Akademijos žiemos apsiaustai|LEATHER_CHESTPLATE:12,LEATHER_BOOTS:12,WHITE_WOOL:192");
            };
            default -> List.of();
        };
    }
}