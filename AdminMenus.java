package lt.eldoria.fronts;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

public final class AdminMenus implements Listener {
    private static final long[] STEPS = {1, 10, 64, 100, 1000, 10000, 1000000, 1000000000};
    private final EldoriaFronts plugin;

    public AdminMenus(EldoriaFronts plugin) { this.plugin = plugin; }

    @Getter
    private static final class Panel implements InventoryHolder {
        private final UUID viewer;
        private final Map<Integer, Runnable> actions = new HashMap<>();
        @Setter private Inventory inventory;

        private Panel(UUID viewer) { this.viewer = viewer; }
    }

    private boolean allowed(Player player) {
        if (player.hasPermission("eldoriafronts.admin")) return true;
        Text.send(plugin, player, "&8🔒 &7Reikalinga teisė: &feldoriafronts.admin&7.");
        return false;
    }

    private Inventory panel(Player player, int size, String title) {
        Panel holder = new Panel(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(holder, size, Text.color("&5✦ &f" + title));
        holder.setInventory(inventory);
        ItemStack filler = Text.icon("BLACK_STAINED_GLASS_PANE", " ");
        for (int slot = 0; slot < size; slot++) inventory.setItem(slot, filler);
        return inventory;
    }

    private void button(Inventory inventory, int slot, String material, String title, Runnable action, String... lore) {
        inventory.setItem(slot, Text.icon(material, "&d&l" + title, lore));
        ((Panel) inventory.getHolder()).getActions().put(slot, action);
    }

    private void itemButton(Inventory inventory, int slot, ItemStack item, Runnable action, String... hints) {
        ItemStack display = item.clone();
        ItemMeta meta = display.getItemMeta();
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add(Text.color("&8&m────────────────────────"));
        for (String hint : hints) lore.add(Text.color(hint));
        meta.setLore(lore);
        display.setItemMeta(meta);
        inventory.setItem(slot, display);
        ((Panel) inventory.getHolder()).getActions().put(slot, action);
    }

    private void open(Player player, Inventory inventory) {
        if (allowed(player)) player.openInventory(inventory);
    }

    private void changed(Player player, String message) {
        plugin.getFronts().adminSave();
        Text.send(plugin, player, "&d✓ &7" + message);
        plugin.getLogger().info("[Admin GUI] " + player.getName() + ": " + ChatColor.stripColor(Text.color(message)));
    }

    private void configured(Player player, String message) {
        plugin.getMenus().closeAll();
        plugin.saveConfig();
        changed(player, message);
    }

    public void home(Player player) {
        if (!allowed(player)) return;
        Inventory inventory = panel(player, 54, "Fortų administravimas");
        inventory.setItem(4, Text.icon("NETHER_STAR", "&d&lELDORIA • VALDYMAS",
                "&8&m────────────────────────", "&8ADMINISTRATORIUS", "", "&7Visi pakeitimai išsaugomi iš karto.",
                "&7Pavojingi veiksmai prašo patvirtinimo.", "&7Daiktų redaktorius kopijuoja tavo daiktus.", "&8&m────────────────────────"));
        int slot = 10;
        for (FrontType type : FrontType.values()) {
            Front front = plugin.getFronts().get(type);
            button(inventory, slot++, type.getIcon(), type.getDisplay(), () -> front(player, type),
                    "&8" + type.getPlace(), "", "&7Įrengtas: &f" + yes(front.ready()), "&7Įjungtas: &f" + yes(front.isEnabled()),
                    "&7Valdo: &f" + plugin.getRaces().name(front.getOwner()),
                    "&7Užiminėja: &f" + (front.getCapturing() == null ? "Niekas" : plugin.getRaces().name(front.getCapturing())),
                    "&7Pauzė: &f" + yes(front.isCapturePaused()), "", "&d» &fAtidaryti visą forto valdymą");
        }
        button(inventory, 20, "CHEST", "Rasės ir arsenalai", () -> races(player, "Rasės valdymui", race -> race(player, race), () -> home(player), 0),
                "&7Fondai, arsenalo daiktai, kontraktų bonusai.", "&d» &fPasirink rasę");
        button(inventory, 22, "COMPARATOR", "Sistemos nustatymai", () -> settings(player), "&7Laikmačiai, bonusai, daiktų efektai.", "&d» &fKeisti skaičius per GUI");
        button(inventory, 24, "ENDER_CHEST", "Arsenalo dėžės turinys", () -> storage(player, null),
                "&7Bendras arsenalo dėžių turinys.", "&7Keičiasi ir jau išduotų dėžių atlygis.", "&d» &fPridėti, pakeisti, pašalinti daiktus");
        button(inventory, 28, "CLOCK", "Visų užėmimų pauzė", () -> {
            for (Front front : plugin.getFronts().all()) plugin.getFronts().adminPause(front, true);
            changed(player, "Visi vykstantys užėmimai pristabdyti."); home(player);
        }, "&7Išsaugomas dabartinis progresas.", "&7Kontrolės laikmatis toliau eina.");
        button(inventory, 29, "LIME_DYE", "Tęsti visus užėmimus", () -> {
            for (Front front : plugin.getFronts().all()) plugin.getFronts().adminPause(front, false);
            changed(player, "Visi pristabdyti užėmimai tęsiami."); home(player);
        }, "&7Vėl galioja žaidėjų buvimo ir PvP taisyklės.");
        button(inventory, 30, "RED_DYE", "Atšaukti visus užėmimus", () -> confirm(player, "Atšaukti visus užėmimus?", () -> {
            for (Front front : plugin.getFronts().all()) plugin.getFronts().adminCancel(front);
            changed(player, "Visi užėmimai atšaukti."); home(player);
        }, () -> home(player), "&7Visų fortų užėmimo progresas bus ištrintas.", "&7Esami savininkai nepasikeis."));
        button(inventory, 31, "WHITE_BANNER", "Visi fortai neutralūs", () -> confirm(player, "Panaikinti visų kontrolę?", () -> {
            for (Front front : plugin.getFronts().all()) plugin.getFronts().adminOwner(front, null);
            changed(player, "Visi fortai padaryti neutralūs."); home(player);
        }, () -> home(player), "&7Pašalina savininkus ir atšaukia užėmimus.", "&7Teritorijos, NPC ir parduotuvės išlieka."));
        button(inventory, 32, "BARRIER", "Išvalyti visų fortų vietas", () -> confirm(player, "Ištrinti visų fortų vietas?", () -> {
            for (Front front : plugin.getFronts().all()) plugin.getFronts().reset(front);
            changed(player, "Visų fortų teritorijos, užėmimo zonos, NPC ir kontrolė išvalyti."); home(player);
        }, () -> home(player), "&cBus pašalintos VISŲ fortų teritorijos, užėmimo zonos ir NPC.", "&7Rasių fondai ir arsenalo daiktai išliks."));
        button(inventory, 37, "EMERALD", "Išmokėti užduoties atlygį", () -> rewardPlayers(player, 0),
                "&7Pasirink prisijungusį žaidėją ir sumą.", "&7Smaragdai su jo rasės fortų bonusu.");
        button(inventory, 45, "REDSTONE", "Perkrauti konfigūraciją", () -> confirm(player, "Perkrauti config.yml?", () -> {
            plugin.getMenus().closeAll(); closeAll(); plugin.reloadConfig();
            changed(player, "Konfigūracija perkrauta; fortų ir rasių duomenys išliko."); home(player);
        }, () -> home(player), "&7Iš naujo perskaito config.yml iš disko.", "&7Tai nėra viso papildinio perkrovimas."));
        button(inventory, 46, "WRITABLE_BOOK", "Išsaugoti duomenis", () -> {
            plugin.saveConfig(); plugin.getFronts().save(); changed(player, "Konfigūracija ir fortų duomenys išsaugoti."); home(player);
        });
        button(inventory, 49, "COMPASS", "Atnaujinti lentelę", () -> home(player));
        button(inventory, 53, "ARROW", "Žaidėjo meniu", () -> plugin.getMenus().overview(player));
        open(player, inventory);
    }

    private void front(Player player, FrontType type) {
        Front front = plugin.getFronts().get(type);
        Inventory inventory = panel(player, 54, type.getDisplay());
        inventory.setItem(4, Text.icon(type.getIcon(), "&d&l" + type.getDisplay(),
                "&8" + type.getPlace(), "", "&7NPC: &f" + type.getNpc(), "&7Įrengtas: &f" + yes(front.ready()),
                "&7Valdo: &f" + plugin.getRaces().name(front.getOwner()),
                "&7Kontrolė: &f" + Text.time((front.getExpiresAt() - System.currentTimeMillis()) / 1000),
                "&7Užiminėja: &f" + (front.getCapturing() == null ? "Niekas" : plugin.getRaces().name(front.getCapturing())),
                "&7Progresas: &f" + front.getProgress() + " / " + plugin.getFronts().captureSeconds() + " s",
                "&7Pauzė: &f" + yes(front.isCapturePaused())));
        button(inventory, 10, "WOODEN_AXE", "Forto teritorija • pos1 čia", () -> confirm(player, "Forto teritorijos pos1?", () -> {
            plugin.getFronts().setCorner(player, front, true); front(player, type);
        }, () -> front(player, type), "&7Naudojama tavo dabartinė vieta.", "&cEsama kontrolė ir užėmimas bus panaikinti."), "&7Bendros forto teritorijos pirmas kampas.", "&7Dabar: &f" + location(front.getPos1()), "&7Ribos apima ir aukštį, NPC ir užėmimo zoną.");
        button(inventory, 11, "STONE_AXE", "Forto teritorija • pos2 čia", () -> confirm(player, "Forto teritorijos pos2?", () -> {
            plugin.getFronts().setCorner(player, front, false); front(player, type);
        }, () -> front(player, type), "&7Naudojama tavo dabartinė vieta.", "&cEsama kontrolė ir užėmimas bus panaikinti."), "&7Bendros forto teritorijos priešingas kampas.", "&7Dabar: &f" + location(front.getPos2()), "&7Ribos apima ir aukštį, NPC ir užėmimo zoną.");
        button(inventory, 12, "VILLAGER_SPAWN_EGG", "Sukurti / perkelti NPC čia", () -> {
            plugin.getFronts().placeNpc(player, front); front(player, type);
        }, "&7Dabar: &f" + location(front.getNpcLocation()), "&7Atsistok teritorijos viduje.", "&7NPC vardas nekeičiamas.");
        button(inventory, 13, "IRON_AXE", "Užėmimo zona • pos1 čia", () -> confirm(player, "Užėmimo zonos pos1?", () -> {
            plugin.getFronts().setCaptureCorner(player, front, true); front(player, type);
        }, () -> front(player, type), "&7Naudojama tavo dabartinė vieta forto viduje.", "&cEsama kontrolė ir užėmimas bus panaikinti."),
                "&7Atskiros užėmimo zonos pirmas kampas.", "&7Dabar: &f" + location(front.getCapturePos1()), "&7Pažymėk ir žaidėjų stovėjimo aukštį.");
        button(inventory, 14, "ENDER_PEARL", "Teleportuotis prie NPC", () -> {
            if (front.getNpcLocation() == null || front.getNpcLocation().getWorld() == null) fail(player, "NPC vieta nenustatyta.");
            else { player.closeInventory(); player.teleport(front.getNpcLocation()); }
        });
        button(inventory, 15, "TOTEM_OF_UNDYING", "Atkurti NPC", () -> {
            if (plugin.getFronts().adminRestoreNpc(front)) changed(player, type.getDisplay() + ": NPC atkurtas.");
            else fail(player, "Pirmiausia nustatyk NPC vietą.");
            front(player, type);
        }, "&7Iš naujo sukuria NPC išsaugotoje vietoje.", "&7Forto kontrolė nepasikeis.");
        button(inventory, 16, "GOLDEN_AXE", "Užėmimo zona • pos2 čia", () -> confirm(player, "Užėmimo zonos pos2?", () -> {
            plugin.getFronts().setCaptureCorner(player, front, false); front(player, type);
        }, () -> front(player, type), "&7Naudojama tavo dabartinė vieta forto viduje.", "&cEsama kontrolė ir užėmimas bus panaikinti."),
                "&7Atskiros užėmimo zonos priešingas kampas.", "&7Dabar: &f" + location(front.getCapturePos2()), "&7Visa zona turi tilpti forto teritorijoje.");
        inventory.setItem(17, Text.icon("MAP", "&d&lDviejų teritorijų sistema",
                "&7Forto teritorija: &f" + yes(front.hasRegion()), "&7Užėmimo zona: &f" + yes(front.hasCaptureRegion()), "",
                "&71. Pažymėk bendrą teritoriją: pos1 ir pos2.", "&72. Jos viduje pažymėk užėmimo zoną: pos1 ir pos2.",
                "&73. Forto viduje sukurk NPC.", "&7Užėmimas prasideda automatiškai stovint zonoje.",
                "&7Puolėjai turi likti užėmimo zonoje.", "&7Priešai forto teritorijoje sustabdo progresą.",
                "&7Abi teritorijos apima X, Y ir Z koordinates."));
        button(inventory, 19, "LIME_DYE", "Pradėti užėmimą rasei", () -> races(player, "Kas užiminės fortą?", race ->
                confirm(player, "Pradėti užėmimą?", () -> {
                    if (plugin.getFronts().adminStart(front, race)) changed(player, type.getDisplay() + ": pradėtas užėmimas rasei " + plugin.getRaces().name(race) + ".");
                    else fail(player, "Fortas turi būti įjungtas ir visiškai įrengtas, rasė turi egzistuoti, o kitame forte negali vykti užėmimas.");
                    front(player, type);
                }, () -> front(player, type), "&7Rasė: &f" + plugin.getRaces().name(race), "&7Ankstesnis užėmimas bus pakeistas.",
                        "&7Galioja įprastos buvimo teritorijoje ir PvP taisyklės."), () -> front(player, type), 0),
                "&7Administratoriui nebūtina priklausyti tai rasei.", "&7Rasės kovotojai turi būti užėmimo zonoje.");
        button(inventory, 20, "CLOCK", front.isCapturePaused() ? "Tęsti užėmimą" : "Pristabdyti užėmimą", () -> {
            if (front.getCapturing() == null) fail(player, "Šiuo metu niekas neužiminėja forto.");
            else {
                plugin.getFronts().adminPause(front, !front.isCapturePaused());
                changed(player, type.getDisplay() + (front.isCapturePaused() ? ": užėmimas pristabdytas." : ": užėmimas tęsiamas."));
            }
            front(player, type);
        }, "&7Pauzės metu neprarandamas progresas.", "&7Nebuvimas teritorijoje nenutraukia pauzės.");
        button(inventory, 21, "RED_DYE", "Atšaukti užėmimą", () -> confirm(player, "Atšaukti užėmimą?", () -> {
            plugin.getFronts().adminCancel(front); changed(player, type.getDisplay() + ": užėmimas atšauktas."); front(player, type);
        }, () -> front(player, type), "&7Progresas bus panaikintas; savininkas išliks."));
        button(inventory, 22, "FIREWORK_ROCKET", "Užbaigti užėmimą dabar", () -> confirm(player, "Užbaigti užėmimą?", () -> {
            if (plugin.getFronts().adminFinish(front)) changed(player, type.getDisplay() + ": užėmimas užbaigtas rankiniu būdu.");
            else fail(player, "Nėra aktyvaus užėmimo arba fortas neparuoštas.");
            front(player, type);
        }, () -> front(player, type), "&7Fortas iš karto atiteks užiminėjančiai rasei.", "&7Žaidėjų buvimo ir priešų patikra praleidžiama."));
        button(inventory, 23, "GOLDEN_HELMET", "Pakeisti valdančią rasę", () -> races(player, "Kam atiteks fortas?", race ->
                confirm(player, "Perduoti fortą rasei?", () -> {
                    if (plugin.getFronts().adminOwner(front, race)) changed(player, type.getDisplay() + ": perduotas rasei " + plugin.getRaces().name(race) + ".");
                    else fail(player, "Fortas turi būti įjungtas ir įrengtas; rasė turi egzistuoti.");
                    front(player, type);
                }, () -> front(player, type), "&7Nauja rasė: &f" + plugin.getRaces().name(race), "&7Iš karto paleidžiamas naujas kontrolės laikmatis."), () -> front(player, type), 0));
        button(inventory, 24, "WHITE_DYE", "Padaryti neutralų", () -> confirm(player, "Panaikinti forto kontrolę?", () -> {
            plugin.getFronts().adminOwner(front, null); changed(player, type.getDisplay() + ": neutralus."); front(player, type);
        }, () -> front(player, type), "&7Pašalinamas savininkas ir užėmimo progresas."));
        button(inventory, 28, "EXPERIENCE_BOTTLE", "Keisti užėmimo progresą", () -> {
            String capturing = front.getCapturing();
            if (capturing == null) { fail(player, "Pirmiausia pradėk užėmimą."); return; }
            number(player, "Užėmimo progresas", front.getProgress(), 0, plugin.getFronts().captureSeconds(), "sekundės", value -> {
                if (!Objects.equals(capturing, front.getCapturing())) fail(player, "Užėmimas pasikeitė. Atidaryk redaktorių iš naujo.");
                else { front.setProgress((int) value); changed(player, type.getDisplay() + ": pakeistas užėmimo progresas."); }
                front(player, type);
            }, () -> front(player, type));
        }, "&7Nustato progresą sekundėmis.", "&7Momentiniam laimėjimui naudok „Užbaigti“. ");
        button(inventory, 29, "REPEATER", "Keisti likusį kontrolės laiką", () -> {
            String owner = front.getOwner();
            if (!controlled(front)) { fail(player, "Neutralus fortas neturi kontrolės laikmačio."); return; }
            number(player, "Kontrolės likutis", (front.getExpiresAt() - System.currentTimeMillis()) / 1000, 1, 31536000, "sekundės nuo patvirtinimo", value -> {
                if (!controlled(front) || !Objects.equals(owner, front.getOwner())) fail(player, "Savininkas arba kontrolė pasikeitė.");
                else { front.setExpiresAt(System.currentTimeMillis() + value * 1000L); changed(player, type.getDisplay() + ": kontrolės likutis " + Text.time(value) + "."); }
                front(player, type);
            }, () -> front(player, type));
        });
        button(inventory, 30, "SUNFLOWER", "Atnaujinti kontrolės laikmatį", () -> {
            if (!controlled(front)) fail(player, "Pirmiausia priskirk savininką.");
            else {
                front.setExpiresAt(System.currentTimeMillis() + Math.max(1, plugin.getConfig().getInt("control-seconds", 10800)) * 1000L);
                changed(player, type.getDisplay() + ": kontrolės laikmatis atnaujintas.");
            }
            front(player, type);
        }, "&7Pradeda pilną nustatytą kontrolės trukmę iš naujo.");
        button(inventory, 31, "WRITABLE_BOOK", "Atnaujinti kontraktą", () -> confirm(player, "Vėl atverti kontraktą?", () -> {
            plugin.getFronts().adminContract(front, false); changed(player, type.getDisplay() + ": kontraktas vėl prieinamas."); front(player, type);
        }, () -> front(player, type), "&7Leidžia dar kartą pristatyti žaliavas šiame cikle.", "&7Naujas atlygis galės būti gautas dar kartą."));
        button(inventory, 32, "EMERALD", "Įvykdyti kontraktą ir išmokėti", () -> confirm(player, "Išmokėti kontrakto atlygį?", () -> {
            if (plugin.getFronts().adminContract(front, true)) changed(player, type.getDisplay() + ": kontrakto atlygis pervestas valdančios rasės fondui.");
            else fail(player, "Kontraktas jau įvykdytas arba nėra aktyvaus savininko / paruošto forto.");
            front(player, type);
        }, () -> front(player, type), "&7Žaliavos nereikalingos. Atlygis patenka į fondą.", "&7Išmokama tik vieną kartą, kol kontraktas neatnaujintas.",
                "&7Dabar įvykdytas: &f" + yes(front.getCompletedContractWindow() == plugin.getFronts().contractWindow())));
        button(inventory, 33, "LEVER", front.isEnabled() ? "Išjungti fortą" : "Įjungti fortą", () -> confirm(player, "Pakeisti forto prieinamumą?", () -> {
            front.setEnabled(!front.isEnabled());
            if (!front.isEnabled()) front.stopCapture();
            changed(player, type.getDisplay() + ": įjungtas = " + yes(front.isEnabled()) + "."); front(player, type);
        }, () -> front(player, type), "&7Išjungus neveiks prekyba ir užėmimas.", "&7Esama kontrolė toliau baigsis pagal laikmatį."));
        button(inventory, 36, "BARRIER", "Pašalinti NPC", () -> confirm(player, "Pašalinti forto NPC?", () -> {
            plugin.getFronts().adminRemoveNpc(front); changed(player, type.getDisplay() + ": NPC pašalintas."); front(player, type);
        }, () -> front(player, type), "&7Pašalinama NPC vieta ir esama kontrolė.", "&7NPC vėliau galėsi sukurti iš naujo."));
        button(inventory, 37, "SHEARS", "Išvalyti užėmimo zoną", () -> confirm(player, "Išvalyti užėmimo zoną?", () -> {
            plugin.getFronts().adminClearCaptureRegion(front); changed(player, type.getDisplay() + ": užėmimo zona išvalyta."); front(player, type);
        }, () -> front(player, type), "&7Pašalinami tik užėmimo zonos kampai ir esama kontrolė.", "&7Bendra forto teritorija ir NPC išliks."));
        if (type == FrontType.MAGIJOS) {
            button(inventory, 38, "BREWING_STAND", "Būrėjų potionų bonusas", () -> {
                if (!controlled(front) || !front.ready()) fail(player, "Pirmiausia priskirk paruoštą fortą rasei.");
                else {
                    front.setBrewingUnlocked(!front.isBrewingUnlocked());
                    changed(player, "Magijos fortas: Būrėjų potionų bonusas = " + yes(front.isBrewingUnlocked()) + ".");
                }
                front(player, type);
            }, "&7Įjungta: &f" + yes(front.isBrewingUnlocked()), "&7Leidžia valdančios rasės Būrėjams gaminti potionus.",
                    "&7Eliksyrininkai potionus gamina ir be forto.");
            button(inventory, 39, "ENCHANTING_TABLE", "Eliksyrininkų užbūrimų bonusas", () -> {
                if (!controlled(front) || !front.ready()) fail(player, "Pirmiausia priskirk paruoštą fortą rasei.");
                else {
                    front.setEnchantingUnlocked(!front.isEnchantingUnlocked());
                    changed(player, "Magijos fortas: Eliksyrininkų užbūrimų bonusas = " + yes(front.isEnchantingUnlocked()) + ".");
                }
                front(player, type);
            }, "&7Įjungta: &f" + yes(front.isEnchantingUnlocked()), "&7Leidžia valdančios rasės Eliksyrininkams užburti.",
                    "&7Būrėjai užbūrimo stalą naudoja ir be forto.");
        }
        button(inventory, 45, "CHEST", "Redaguoti NPC parduotuvę", () -> shop(player, type), "&7Kainos, kiekiai, prekės ir supirkimas.", "&7Galima pridėti daiktą iš savo inventoriaus.");
        button(inventory, 48, "TNT", "Visiškai išvalyti šį fortą", () -> confirm(player, "Išvalyti forto nustatymus?", () -> {
            plugin.getFronts().reset(front); changed(player, type.getDisplay() + ": abi teritorijos, NPC ir kontrolė išvalyti."); front(player, type);
        }, () -> front(player, type), "&cPašalina abi teritorijas, NPC ir savininką.", "&7Prekės, rasių fondai ir arsenalai lieka."));
        button(inventory, 49, "COMPASS", "Atnaujinti lentelę", () -> front(player, type));
        button(inventory, 53, "ARROW", "Pagrindinis valdymas", () -> home(player));
        open(player, inventory);
    }

    private void races(Player player, String title, Consumer<String> select, Runnable back, int page) {
        Map<String, String> races = new LinkedHashMap<>(plugin.getRaces().races());
        for (String id : plugin.getFronts().accountRaces()) races.putIfAbsent(id, id);
        List<String> ids = new ArrayList<>(races.keySet());
        Inventory inventory = panel(player, 54, title);
        for (int i = page * 45; i < Math.min(ids.size(), page * 45 + 45); i++) {
            String id = ids.get(i);
            button(inventory, i % 45, "WHITE_BANNER", races.get(id), () -> select.accept(id),
                    "&8RASĖ", "", "&7ID: &f" + id, "&7Valdomi fortai: &f" + plugin.getFronts().owned(id), "&d» &fPasirinkti");
        }
        if (page > 0) button(inventory, 45, "ARROW", "Ankstesnis", () -> races(player, title, select, back, page - 1));
        if ((page + 1) * 45 < ids.size()) button(inventory, 50, "ARROW", "Kitas", () -> races(player, title, select, back, page + 1));
        button(inventory, 49, "PAPER", "Puslapis " + (page + 1), () -> races(player, title, select, back, page), "&7Naudojamos tikros rasių papildinio rasės.");
        button(inventory, 53, "ARROW", "Atgal", back);
        open(player, inventory);
    }

    private void race(Player player, String race) {
        RaceAccount account = plugin.getFronts().account(race);
        Inventory inventory = panel(player, 54, "Rasės administravimas");
        inventory.setItem(4, Text.icon("WHITE_BANNER", "&d&l" + plugin.getRaces().name(race),
                "&8" + race, "", "&7Fondas: &f" + Text.money(account.getBalance()) + " smaragdų", "&7Arsenalas: &f" + account.getArsenal().size() + " / 45",
                "&7Kontrakto bonusas: &f" + yes(account.isContractBoost()), "&7Valdomi fortai: &f" + plugin.getFronts().owned(race)));
        button(inventory, 10, "CHEST", "Redaguoti arsenalą", () -> storage(player, race), "&7Pridėti, pakeisti, kopijuoti ir pašalinti daiktus.");
        button(inventory, 12, "EMERALD", "Nustatyti fondo balansą", () -> number(player, "Rasės fondas", (long) account.getBalance(), 0, 1000000000000L, "smaragdai", value -> {
            account.setBalance(value); changed(player, "Rasės " + race + " fondas nustatytas į " + Text.money(value) + " smaragdų."); race(player, race);
        }, () -> race(player, race)), "&7Dabar: &f" + Text.money(account.getBalance()) + " smaragdų", "&7Tai administracinis balanso nustatymas.", "&7Tavo inventoriaus smaragdai neimami.");
        button(inventory, 14, "PAPER", "Kontrakto +25% bonusas", () -> {
            account.setContractBoost(!account.isContractBoost()); changed(player, "Rasės " + race + " kontrakto bonusas: " + yes(account.isContractBoost()) + "."); race(player, race);
        }, "&7Dabar: &f" + yes(account.isContractBoost()), "&7Spustelėjus perjungiamas.");
        button(inventory, 16, "CLOCK", "Atnaujinti arsenalo dėžės laikmatį", () -> confirm(player, "Leisti vėl atsiimti dėžę?", () -> {
            account.setLastSupply(0); changed(player, "Rasės " + race + " tiekimo dėžės laukimas panaikintas."); race(player, race);
        }, () -> race(player, race), "&7Rasei vis tiek reikės valdyti visus 3 fortus."));
        button(inventory, 20, "ENDER_CHEST", "Duoti tiekimo dėžę į arsenalą", () -> confirm(player, "Pridėti nemokamą dėžę?", () -> {
            if (account.getArsenal().size() >= 45) fail(player, "Rasės arsenalas pilnas.");
            else {
                account.getArsenal().add(plugin.getItems().create(Catalog.kind("supply")));
                changed(player, "Rasei " + race + " į arsenalą pridėta administracinė tiekimo dėžė.");
            }
            race(player, race);
        }, () -> race(player, race), "&7Administracinis įdėjimas nereikalauja fortų ar smaragdų.", "&7Dėžės naudojimui reikia visų 3 fortų."));
        button(inventory, 22, "RED_DYE", "Išvalyti fondą", () -> confirm(player, "Nustatyti fondą į nulį?", () -> {
            account.setBalance(0); changed(player, "Rasės " + race + " fondas išvalytas."); race(player, race);
        }, () -> race(player, race), "&cVisi rasės fondo smaragdai bus panaikinti."));
        button(inventory, 24, "TNT", "Išvalyti arsenalą", () -> confirm(player, "Pašalinti visus rasės daiktus?", () -> {
            account.getArsenal().clear(); plugin.getMenus().closeAll(); changed(player, "Rasės " + race + " arsenalas išvalytas."); race(player, race);
        }, () -> race(player, race), "&cVisi šios rasės arsenalo daiktai bus ištrinti."));
        button(inventory, 49, "COMPASS", "Atnaujinti", () -> race(player, race));
        button(inventory, 53, "ARROW", "Pasirinkti kitą rasę", () -> races(player, "Rasės valdymui", id -> race(player, id), () -> home(player), 0));
        open(player, inventory);
    }

    private List<ItemStack> contents(String race) {
        List<ItemStack> result = new ArrayList<>();
        List<ItemStack> source = race == null ? plugin.getItems().supplyContents() : plugin.getFronts().account(race).getArsenal();
        for (ItemStack item : source) result.add(item.clone());
        return result;
    }

    private void storeContents(Player player, String race, List<ItemStack> contents) {
        plugin.getMenus().closeAll();
        if (race == null) {
            plugin.getConfig().set("supply-contents", contents);
            configured(player, "Pakeistas tiekimo dėžės turinys.");
        } else {
            List<ItemStack> arsenal = plugin.getFronts().account(race).getArsenal();
            arsenal.clear();
            for (ItemStack item : contents) arsenal.add(item.clone());
            changed(player, "Pakeisti rasės " + race + " arsenalo daiktai.");
        }
    }

    private void storage(Player player, String race) {
        Inventory inventory = panel(player, 54, race == null ? "Tiekimo dėžės daiktai" : "Arsenalo redaktorius");
        List<ItemStack> items = contents(race);
        for (int i = 0; i < Math.min(45, items.size()); i++) {
            int index = i;
            ItemStack snapshot = items.get(i).clone();
            itemButton(inventory, i, snapshot, () -> storageItem(player, race, index, snapshot),
                    "&8ADMINISTRAVIMAS", "&7Pozicija: &f" + (i + 1), "&d» &fKeisti kiekį / daiktą / pašalinti");
        }
        button(inventory, 45, "HOPPER", "Pridėti daiktą iš inventoriaus", () -> picker(player, item -> {
            List<ItemStack> next = contents(race);
            if (next.size() >= 45) fail(player, "Pasiektas 45 daiktų rinkinukų limitas.");
            else { next.add(item.clone()); storeContents(player, race, next); }
            storage(player, race);
        }, () -> storage(player, race)), "&7Kopijuoja pasirinktą daiktą su visu jo turiniu.", "&7Tavo daiktas NEPAIMAMAS.");
        button(inventory, 46, "TNT", "Pašalinti visus daiktus", () -> confirm(player, "Ištrinti visą turinį?", () -> {
            storeContents(player, race, List.of()); storage(player, race);
        }, () -> storage(player, race), "&cVisi čia rodomi daiktai bus ištrinti.", "&7Tiekimo dėžė gali būti ir tuščia."));
        inventory.setItem(48, Text.icon("PAPER", "&d&lRedagavimo tvarka", "&7Pakeitimai įsigalioja iš karto.", "&7Tai ne įprasta daiktų saugykla.", "&7Daiktus rinkis viršutiniame pasirinkimo lange.",
                "&7Išsaugomi vardai, lore, enchantai ir modeliai.", "&7Rinkinukai: &f" + items.size() + " / 45"));
        button(inventory, 49, "COMPASS", "Atnaujinti", () -> storage(player, race));
        button(inventory, 53, "ARROW", "Atgal", () -> { if (race == null) home(player); else race(player, race); });
        open(player, inventory);
    }

    private boolean sameItem(Player player, String race, int index, ItemStack expected) {
        List<ItemStack> current = contents(race);
        if (index >= 0 && index < current.size() && current.get(index).equals(expected)) return true;
        fail(player, "Daiktai pasikeitė. Pasirink daiktą iš naujo.");
        storage(player, race);
        return false;
    }

    private void storageItem(Player player, String race, int index, ItemStack snapshot) {
        if (!sameItem(player, race, index, snapshot)) return;
        Inventory inventory = panel(player, 27, "Daikto redagavimas");
        inventory.setItem(4, snapshot.clone());
        button(inventory, 10, "HOPPER", "Pakeisti kitu daiktu", () -> picker(player, replacement -> {
            if (!sameItem(player, race, index, snapshot)) return;
            List<ItemStack> next = contents(race); next.set(index, replacement.clone()); storeContents(player, race, next); storage(player, race);
        }, () -> storageItem(player, race, index, snapshot)), "&7Kopijuoja pasirinktą tavo inventoriaus daiktą.");
        button(inventory, 11, "COMPARATOR", "Keisti kiekį", () -> number(player, "Daikto kiekis", snapshot.getAmount(), 1, snapshot.getMaxStackSize(), "daiktai", value -> {
            if (!sameItem(player, race, index, snapshot)) return;
            List<ItemStack> next = contents(race); next.get(index).setAmount((int) value); storeContents(player, race, next); storage(player, race);
        }, () -> storageItem(player, race, index, snapshot)));
        button(inventory, 12, "PAPER", "Padaryti kopiją", () -> {
            if (!sameItem(player, race, index, snapshot)) return;
            List<ItemStack> next = contents(race);
            if (next.size() >= 45) fail(player, "Daiktams nebeliko vietos.");
            else { next.add(snapshot.clone()); storeContents(player, race, next); }
            storage(player, race);
        }, "&7Administracinė kopija į šio sąrašo galą.");
        button(inventory, 14, "CHEST", "Kopijuoti į savo inventorių", () -> {
            if (!sameItem(player, race, index, snapshot)) return;
            if (!Text.room(player, List.of(snapshot))) fail(player, "Tavo inventorius pilnas.");
            else { player.getInventory().addItem(snapshot.clone()); changed(player, "Administratoriui nukopijuotas redaguojamas daiktas."); }
            storageItem(player, race, index, snapshot);
        }, "&7Originalas arsenale / dėžėje išliks.");
        button(inventory, 15, "BARRIER", "Pašalinti šį daiktą", () -> confirm(player, "Pašalinti pasirinktą daiktą?", () -> {
            if (!sameItem(player, race, index, snapshot)) return;
            List<ItemStack> next = contents(race); next.remove(index); storeContents(player, race, next); storage(player, race);
        }, () -> storageItem(player, race, index, snapshot), "&cBus ištrintas visas pasirinktas rinkinukas."));
        button(inventory, 26, "ARROW", "Atgal", () -> storage(player, race));
        open(player, inventory);
    }

    private void picker(Player player, Consumer<ItemStack> selected, Runnable back) {
        Inventory inventory = panel(player, 54, "Pasirink savo daiktą");
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack original = contents[i];
            if (original == null || original.getType().isAir()) continue;
            ItemStack snapshot = original.clone();
            itemButton(inventory, i, snapshot, () -> selected.accept(snapshot.clone()),
                    "&8DAIKTO ŠABLONAS", "&7Kopijuojama su kiekiu ir visa metainformacija.", "&7Tavo inventoriaus daiktas nebus paimtas.", "&d» &fPasirinkti šį daiktą");
        }
        button(inventory, 49, "COMPASS", "Atnaujinti savo daiktus", () -> picker(player, selected, back));
        button(inventory, 53, "ARROW", "Atgal", back);
        open(player, inventory);
    }

    private void shop(Player player, FrontType type) {
        shop(player, type, 0);
    }

    private void shop(Player player, FrontType type, int requestedPage) {
        Inventory inventory = panel(player, 54, "NPC prekių redaktorius");
        List<Product> products = Catalog.entries(type);
        int pages = Math.max(1, (products.size() + 44) / 45);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        for (int i = page * 45; i < Math.min(products.size(), (page + 1) * 45); i++) {
            Product product = products.get(i);
            String path = Catalog.path(type, product.getId());
            itemButton(inventory, i % 45, plugin.getItems().create(product), () -> product(player, type, product.getId()),
                    "&d&l" + product.getName(), "&8" + product.getId(), "", "&7Įjungta: &f" + yes(plugin.getConfig().getBoolean(path + ".enabled", true)),
                    "&7Veiksmas: &f" + (product.isSell() ? "NPC superka iš žaidėjo" : "NPC parduoda žaidėjui"),
                    "&7Kaina: &f" + Text.money(plugin.getFronts().price(plugin.getFronts().get(type), product)) + " smaragdų",
                    "&7Kiekis už kainą: &f" + product.getAmount(), "&d» &fRedaguoti prekę");
        }
        button(inventory, 45, "HOPPER", "Pridėti naują prekę", () -> picker(player, item -> {
            String id = "custom_" + UUID.randomUUID().toString().replace("-", "");
            String path = Catalog.path(type, id);
            plugin.getConfig().set(path + ".custom", true);
            plugin.getConfig().set(path + ".item", item.clone());
            plugin.getConfig().set(path + ".amount", item.getAmount());
            plugin.getConfig().set(path + ".name", item.hasItemMeta() && item.getItemMeta().hasDisplayName() ? item.getItemMeta().getDisplayName() : item.getType().name());
            plugin.getConfig().set(path + ".price", 1);
            configured(player, type.getDisplay() + ": pridėta nauja prekė, pradinė kaina 1 smaragdas."); product(player, type, id);
        }, () -> shop(player, type, page)), "&7Pasirink savo daiktą. Jis bus kopijuojamas.", "&7Po pridėjimo nustatyk kainą ir veiksmą.", "&7Prekių sąrašas automatiškai skaidomas puslapiais.");
        if (page > 0) button(inventory, 46, "ARROW", "Ankstesnis puslapis", () -> shop(player, type, page - 1));
        button(inventory, 48, "BARRIER", "Išvalyti prekių sąrašą", () -> confirm(player, "Pašalinti visas NPC prekes?", () -> {
            for (Product entry : Catalog.entries(type)) {
                String entryPath = Catalog.path(type, entry.getId());
                if (plugin.getConfig().getBoolean(entryPath + ".custom")) plugin.getConfig().set(entryPath, null);
                else plugin.getConfig().set(entryPath + ".deleted", true);
            }
            configured(player, type.getDisplay() + ": išvalytas NPC prekių sąrašas."); shop(player, type);
        }, () -> shop(player, type, page), "&cVisos šio NPC prekės bus pašalintos.", "&7Tada galėsi pridėti tik savo norimus daiktus."));
        button(inventory, 49, "COMPASS", "Puslapis " + (page + 1) + " / " + pages, () -> shop(player, type, page), "&7Iš viso prekių: &f" + products.size());
        button(inventory, 50, "MILK_BUCKET", "Atkurti pradinį sąrašą", () -> confirm(player, "Atkurti pradines NPC prekes?", () -> {
            plugin.getConfig().set("shops." + type.getId(), null);
            configured(player, type.getDisplay() + ": atkurtas pradinis NPC prekių sąrašas."); shop(player, type);
        }, () -> shop(player, type, page), "&cBus pašalintos tavo pridėtos prekės ir kainų pakeitimai.", "&7Bus grąžintos visos pradinės šio forto prekės."));
        if (page + 1 < pages) button(inventory, 52, "ARROW", "Kitas puslapis", () -> shop(player, type, page + 1));
        button(inventory, 53, "ARROW", "Forto valdymas", () -> front(player, type));
        open(player, inventory);
    }

    private Product findProduct(FrontType type, String id) {
        return Catalog.entries(type).stream().filter(product -> product.getId().equals(id)).findFirst().orElse(null);
    }

    private boolean setProduct(Player player, FrontType type, String id, String key, Object value) {
        if (findProduct(type, id) == null) { fail(player, "Ši prekė jau pašalinta."); shop(player, type); return false; }
        plugin.getConfig().set(Catalog.path(type, id) + "." + key, value);
        configured(player, type.getDisplay() + ": pakeista prekė " + id + " (" + key + ").");
        return true;
    }

    private void product(Player player, FrontType type, String id) {
        Product product = findProduct(type, id);
        if (product == null) { fail(player, "Prekė nebeegzistuoja."); shop(player, type); return; }
        String path = Catalog.path(type, id);
        Inventory inventory = panel(player, 36, "Prekės administravimas");
        ItemStack template = plugin.getItems().create(product);
        itemButton(inventory, 4, template, () -> product(player, type, id), "&d&l" + product.getName(), "&7Kiekis: &f" + product.getAmount(), "&7ID: &f" + id);
        button(inventory, 10, "EMERALD", "Keisti kainą", () -> number(player, "Prekės kaina", (long) plugin.getFronts().price(plugin.getFronts().get(type), product), 1, 1_000_000_000_000L, "tikslus smaragdų kiekis", value -> {
            if (setProduct(player, type, id, "price", value)) product(player, type, id);
        }, () -> product(player, type, id)), "&7Dabar: &f" + Text.money(plugin.getFronts().price(plugin.getFronts().get(type), product)) + " smaragdų", "&7Kaina neapvalinama. Blokas vertas 9 smaragdų.", "&7Mainai turi tilpti žaidėjo inventoriuje.");
        button(inventory, 11, "COMPARATOR", "Keisti komplekto kiekį", () -> number(player, "Prekės kiekis", product.getAmount(), 1, template.getMaxStackSize(), "daiktai už nurodytą kainą", value -> {
            if (setProduct(player, type, id, "amount", value)) product(player, type, id);
        }, () -> product(player, type, id)), "&7Pasirink, kiek daiktų gaunama už vieną kainą.");
        button(inventory, 12, "HOPPER", "Pakeisti parduodamą daiktą", () -> picker(player, item -> {
            if (findProduct(type, id) == null) { shop(player, type); return; }
            plugin.getConfig().set(path + ".item", item.clone());
            plugin.getConfig().set(path + ".amount", item.getAmount());
            plugin.getConfig().set(path + ".name", item.hasItemMeta() && item.getItemMeta().hasDisplayName() ? item.getItemMeta().getDisplayName() : item.getType().name());
            configured(player, type.getDisplay() + ": pakeistas prekės " + id + " daikto šablonas."); product(player, type, id);
        }, () -> product(player, type, id)), "&7Išsaugomas tikslus tavo pasirinktas daiktas.", "&7Jis pakeičia ankstesnį specialų daiktą.", "&7Jo pavadinimas tampa prekės pavadinimu.");
        button(inventory, 14, "LEVER", "Įjungti / išjungti prekę", () -> {
            if (setProduct(player, type, id, "enabled", !plugin.getConfig().getBoolean(path + ".enabled", true))) product(player, type, id);
        }, "&7Dabar: &f" + yes(plugin.getConfig().getBoolean(path + ".enabled", true)));
        button(inventory, 15, "EMERALD", "Perjungti pardavimą / supirkimą", () -> confirm(player, "Pakeisti prekybos kryptį?", () -> {
            Product current = findProduct(type, id);
            if (current != null && setProduct(player, type, id, "sell", !current.isSell())) product(player, type, id);
            else shop(player, type);
        }, () -> product(player, type, id), "&7Dabar: &f" + (product.isSell() ? "NPC superka" : "NPC parduoda"),
                "&7Supirkimas reikalauja atitinkančio daikto.", "&7Įvertink kainą, kad nesukurtum smaragdų ciklo."));
        button(inventory, 19, "CHEST", "Gauti tikslų prekės pavyzdį", () -> {
            Product current = findProduct(type, id);
            if (current == null) { shop(player, type); return; }
            List<ItemStack> items = plugin.getItems().bundle(current, 1);
            if (!Text.room(player, items)) fail(player, "Inventoriuje nepakanka vietos.");
            else {
                for (ItemStack item : items) player.getInventory().addItem(item.clone());
                changed(player, "Gautas administracinis prekės pavyzdys: " + current.getName() + ".");
            }
            product(player, type, id);
        }, "&7Nemokama administracinė kopija bandymams.");
        boolean custom = plugin.getConfig().getBoolean(path + ".custom");
        button(inventory, 21, "BARRIER", "Ištrinti šią prekę", () -> confirm(player, "Pašalinti prekę iš prekybos?", () -> {
            if (findProduct(type, id) != null) {
                if (custom) plugin.getConfig().set(path, null); else plugin.getConfig().set(path + ".deleted", true);
                configured(player, type.getDisplay() + ": prekė " + id + " pašalinta iš prekybos.");
            }
            shop(player, type);
        }, () -> product(player, type, id), "&7Prekė dings iš NPC ir redaktoriaus sąrašo.", "&7Pradinį sąrašą gali atkurti sąrašo lange."));
        if (!custom) button(inventory, 23, "MILK_BUCKET", "Atkurti originalią prekę", () -> confirm(player, "Grąžinti originalią prekę?", () -> {
            plugin.getConfig().set(path, null); configured(player, type.getDisplay() + ": atkurta originali prekė " + id + "."); product(player, type, id);
        }, () -> product(player, type, id), "&7Atkuria originalų daiktą, kainą, kiekį ir veiksmą."));
        button(inventory, 35, "ARROW", "NPC prekių sąrašas", () -> shop(player, type));
        open(player, inventory);
    }

    @Getter
    @AllArgsConstructor
    private enum Setting {
        CAPTURE("capture-seconds", "Užėmimo trukmė", "CLOCK", 300, 1, 86400, 1, "sekundės"),
        CONTROL("control-seconds", "Kontrolės trukmė", "CLOCK", 10800, 1, 31536000, 1, "sekundės"),
        ABANDON("abandon-seconds", "Užpuolikų pasitraukimo laukimas", "WHITE_BANNER", 30, 1, 3600, 1, "sekundės"),
        CONTRACT("contract-seconds", "Kontraktų ciklas", "WRITABLE_BOOK", 1800, 60, 86400, 1, "sekundės"),
        SMITH("smith-buff-seconds", "Kalvystės efektų trukmė", "ANVIL", 900, 1, 86400, 1, "sekundės"),
        POLISH("weapon-polish-damage", "Weapon Polish žala", "IRON_SWORD", 2, 0, 10000, 10, "dešimtadaliai • 10 = 1 žalos"),
        ARMOR("reinforcement-reduction", "Armor Reinforcement apsauga", "IRON_CHESTPLATE", 0.08, 0, 100, 100, "% vienai šarvo daliai"),
        UPGRADE_DAMAGE("upgrade-damage", "Legendinio patobulinimo žala", "DIAMOND_SWORD", 1, 0, 10000, 10, "dešimtadaliai • 10 = 1 žalos"),
        UPGRADE_ARMOR("upgrade-reduction", "Legendinio patobulinimo apsauga", "DIAMOND_CHESTPLATE", 0.03, 0, 100, 100, "% vienai šarvo daliai"),
        BONUS_TWO("quest-bonus-two-fronts", "2 fortų užduočių bonusas", "EMERALD", 0.05, 0, 100, 100, "%"),
        BONUS_THREE("quest-bonus-three-fronts", "3 fortų užduočių bonusas", "EMERALD_BLOCK", 0.10, 0, 100, 100, "%"),
        SUPPLY("supply-crate-cooldown-seconds", "Tiekimo dėžės laukimas", "ENDER_CHEST", 10800, 60, 31536000, 1, "sekundės");

        private final String key;
        private final String title;
        private final String icon;
        private final double fallback;
        private final long min;
        private final long max;
        private final int scale;
        private final String unit;
    }

    private void settings(Player player) {
        Inventory inventory = panel(player, 54, "Sistemos nustatymai");
        int slot = 9;
        for (Setting setting : Setting.values()) {
            long value = Math.round(plugin.getConfig().getDouble(setting.getKey(), setting.getFallback()) * setting.getScale());
            button(inventory, slot++, setting.getIcon(), setting.getTitle(), () -> number(player, setting.getTitle(), value,
                    setting.getMin(), setting.getMax(), setting.getUnit(), selected -> {
                        if (setting.getScale() == 1) plugin.getConfig().set(setting.getKey(), selected);
                        else plugin.getConfig().set(setting.getKey(), selected / (double) setting.getScale());
                        configured(player, setting.getTitle() + ": " + Text.money(selected) + " " + setting.getUnit() + "."); settings(player);
                    }, () -> settings(player)), "&7Dabar: &f" + Text.money(value) + " &7" + setting.getUnit(), "&d» &fKeisti reikšmę");
        }
        inventory.setItem(40, Text.icon("PAPER", "&d&lĮsigaliojimas", "&7Naujos trukmės taikomos iš karto veiksmams.", "&7Esama kontrolės pabaiga lieka nepakeista.",
                "&7Ją keisk atskiro forto valdymo lange.", "&7Kontraktų ciklo keitimas keičia bendrą ciklą."));
        button(inventory, 53, "ARROW", "Pagrindinis valdymas", () -> home(player));
        open(player, inventory);
    }

    private void rewardPlayers(Player player, int page) {
        List<Player> targets = new ArrayList<>(Bukkit.getOnlinePlayers());
        Inventory inventory = panel(player, 54, "Užduoties atlygio gavėjas");
        for (int i = page * 45; i < Math.min(targets.size(), page * 45 + 45); i++) {
            Player target = targets.get(i);
            button(inventory, i % 45, "PLAYER_HEAD", target.getName(), () -> number(player, "Bazinė atlygio suma", 1, 1, 20736, "smaragdai • prieš fortų bonusą", value -> {
                if (!target.isOnline() || !plugin.awardQuestCoins(target, value)) fail(player, "Atlygis neišmokėtas: žaidėjas atsijungė arba jo inventorius pilnas.");
                else changed(player, "Žaidėjui " + target.getName() + " išmokėtas užduoties atlygis, bazė " + value + " smaragdų.");
                rewardPlayers(player, page);
            }, () -> rewardPlayers(player, page)), "&7Išmokama smaragdais / smaragdų blokais.", "&7Taikomas rasės fortų bonusas.");
        }
        if (page > 0) button(inventory, 45, "ARROW", "Ankstesnis", () -> rewardPlayers(player, page - 1));
        if ((page + 1) * 45 < targets.size()) button(inventory, 50, "ARROW", "Kitas", () -> rewardPlayers(player, page + 1));
        button(inventory, 49, "COMPASS", "Atnaujinti", () -> rewardPlayers(player, page));
        button(inventory, 53, "ARROW", "Atgal", () -> home(player));
        open(player, inventory);
    }

    private void number(Player player, String title, long value, long min, long max, String unit, LongConsumer apply, Runnable back) {
        long current = Math.max(min, Math.min(max, value));
        Inventory inventory = panel(player, 54, title);
        inventory.setItem(4, Text.icon("PAPER", "&d&l" + Text.money(current), "&8REIKŠMĖ", "", "&7Vienetai: &f" + unit,
                "&7Min.: &f" + Text.money(min), "&7Maks.: &f" + Text.money(max), "&7Laikas, jei sekundės: &f" + Text.time(current),
                "&7Nieko nekeičia, kol nepatvirtinsi."));
        for (int i = 0; i < STEPS.length; i++) {
            long step = STEPS[i];
            button(inventory, 9 + i, "RED_DYE", "− " + Text.money(step), () -> number(player, title, Math.max(min, current - step), min, max, unit, apply, back));
            button(inventory, 27 + i, "LIME_DYE", "+ " + Text.money(step), () -> number(player, title, Math.min(max, current + step), min, max, unit, apply, back));
        }
        button(inventory, 43, "REDSTONE", "Minimali reikšmė", () -> number(player, title, min, min, max, unit, apply, back));
        button(inventory, 44, "DIAMOND", "Maksimali reikšmė", () -> number(player, title, max, min, max, unit, apply, back));
        button(inventory, 49, "EMERALD_BLOCK", "Patvirtinti: " + Text.money(current), () -> apply.accept(current), "&d» &fIšsaugoti šią reikšmę");
        button(inventory, 53, "ARROW", "Atšaukti ir grįžti", back, "&7Reikšmė nebus pakeista.");
        open(player, inventory);
    }

    private void confirm(Player player, String title, Runnable action, Runnable back, String... details) {
        Inventory inventory = panel(player, 27, "Veiksmo patvirtinimas");
        inventory.setItem(4, Text.icon("PAPER", "&d&l" + title, Arrays.asList(details)));
        button(inventory, 11, "LIME_CONCRETE", "Taip, patvirtinu", action, "&7Veiksmas įsigalios iš karto.");
        button(inventory, 15, "RED_CONCRETE", "Ne, grįžti", back, "&7Jokie pakeitimai nebus atlikti.");
        open(player, inventory);
    }

    private boolean controlled(Front front) { return front.getOwner() != null && front.getExpiresAt() > System.currentTimeMillis(); }
    private String yes(boolean value) { return value ? "Taip" : "Ne"; }
    private void fail(Player player, String message) { Text.send(plugin, player, "&d! &7" + message); }

    private String location(Location location) {
        if (location == null) return "Nenustatyta";
        return (location.getWorld() == null ? "Neįkeltas pasaulis" : location.getWorld().getName())
                + " " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Panel panel)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!panel.getViewer().equals(player.getUniqueId()) || !allowed(player)) {
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
            return;
        }
        if (event.getRawSlot() < 0 || event.getRawSlot() >= panel.getInventory().getSize()
                || (!event.isLeftClick() && !event.isRightClick())) return;
        Runnable action = panel.getActions().get(event.getRawSlot());
        if (action == null) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != panel) return;
            if (!allowed(player)) { player.closeInventory(); return; }
            action.run();
        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Panel) event.setCancelled(true);
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Panel) player.closeInventory();
        }
    }
}