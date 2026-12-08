package lt.eldoria.fronts;

import lombok.Getter;
import lombok.Setter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class Menus implements Listener {
    private static final int[] FRONT_SLOTS = {11, 13, 15};
    private final EldoriaFronts plugin;

    public Menus(EldoriaFronts plugin) { this.plugin = plugin; }

    @Getter
    private static final class View implements InventoryHolder {
        private final String kind;
        private final FrontType type;
        private final String race;
        @Setter private Inventory inventory;
        @Setter private String contractCycle;
        @Setter private List<Product> products = List.of();
        @Setter private int shopPage;
        @Setter private List<PlayerContracts.Offer> contractOffers = List.of();
        @Setter private int contractPage;

        private View(String kind, FrontType type, String race) {
            this.kind = kind;
            this.type = type;
            this.race = race;
        }
    }

    private Inventory create(Player player, String kind, FrontType type, int size, String title) {
        View holder = new View(kind, type, plugin.getRaces().race(player));
        Inventory inventory = Bukkit.createInventory(holder, size, Text.color(title));
        holder.setInventory(inventory);
        if (kind.equals("contracts")) holder.setContractCycle(plugin.getContracts().cycle());
        ItemStack filler = Text.icon("BLACK_STAINED_GLASS_PANE", " ");
        for (int slot = 0; slot < size; slot++) inventory.setItem(slot, filler);
        return inventory;
    }

    public void overview(Player player) {
        Inventory inventory = create(player, "overview", null, 36, plugin.getConfig().getString("title", "&5✦ &fEldoria fortai"));
        int index = 0;
        for (FrontType type : FrontType.values()) {
            Front front = plugin.getFronts().get(type);
            String owner = front.getExpiresAt() > System.currentTimeMillis() ? front.getOwner() : null;
            List<String> lore = new ArrayList<>(List.of(
                    "&8&m────────────────────────", "&8" + type.getPlace().toUpperCase(java.util.Locale.ROOT), "",
                    "&7NPC: &f" + type.getNpc(), "&7Valdo: &f" + plugin.getRaces().name(owner), "",
                    "&dPažanga", "&7Būsena: &f" + (front.ready() ? "Paruošta" : "Neįrengta"),
                    "&7Kontrolė: &f" + (owner == null ? "Neutralus" : Text.time((front.getExpiresAt() - System.currentTimeMillis()) / 1000)),
                    "&7Užėmimas: &f" + (front.getCapturing() == null ? "Nevyksta" : plugin.getRaces().name(front.getCapturing())), "",
                    "&dAtlygis", "&7Išskirtinė NPC parduotuvė ir tiekimo kontraktai.", "",
                    "&d» &fSpustelk peržiūrėti informaciją", "&7Prekyba tik tiesiogiai paspaudus NPC.",
                    "&8&m────────────────────────"));
            lore.addAll(6, plugin.getFronts().benefits(front));
            if (front.hasCaptureRegion()) {
                org.bukkit.Location first = front.getCapturePos1();
                org.bukkit.Location second = front.getCapturePos2();
                lore.addAll(6, List.of("&dUžėmimo zonos ribos", "&7Pasaulis: &f" + first.getWorld().getName(),
                        "&7Pos1: &f" + first.getBlockX() + ", " + first.getBlockY() + ", " + first.getBlockZ(),
                        "&7Pos2: &f" + second.getBlockX() + ", " + second.getBlockY() + ", " + second.getBlockZ(),
                        "&7Atsistok šioje zonoje — užėmimas prasidės automatiškai.", ""));
            }
            inventory.setItem(FRONT_SLOTS[index++], Text.icon(type.getIcon(), "&d&l" + type.getDisplay(), lore));
        }
        inventory.setItem(31, Text.icon("CHEST", "&d&lRasės arsenalas", "&8BENDRI RESURSAI", "", "&7Bendri rasės daiktai.", "&d» &fSpustelk peržiūrėti"));
        inventory.setItem(32, Text.icon("PAPER", "&d&lArsenalo dėžė", "&8RASĖS BONUSAS", "", "&7Reikia valdyti &fvisus 3 fortus&7.", "&7Dėžė pristatoma į bendrą arsenalą.", "&d» &fSpustelk atsiimti"));
        inventory.setItem(28, Text.icon("WRITABLE_BOOK", "&d&lProfesijų kontraktai", "&7Tik tavo profesijų užduotys valdomuose fortuose.", "&7Atlygiai: profesijos XP ir smaragdai.", "&d» &fPeržiūrėti savo kontraktus"));
        if (player.hasPermission("eldoriafronts.admin")) inventory.setItem(35, Text.icon("COMMAND_BLOCK", "&d&lAdministratoriaus valdymas", "&d» &fFortai, rasės, arsenalas ir parduotuvės"));
        player.openInventory(inventory);
    }

    public void shop(Player player, Front front) {
        shop(player, front, false);
    }

    public void npcShop(Player player, Front front) {
        if (!plugin.getFronts().access(player, front)) { plugin.getFronts().denied(player); return; }
        shop(player, front, true);
    }

    private void shop(Player player, Front front, boolean trading) {
        shop(player, front, trading, 0);
    }

    private void shop(Player player, Front front, boolean trading, int requestedPage) {
        if (trading && !plugin.getFronts().access(player, front)) { plugin.getFronts().denied(player); return; }
        Inventory inventory = create(player, trading ? "npc-shop" : "shop", front.getType(), 54, "&5✦ &f" + front.getType().getPlace());
        List<Product> products = Catalog.products(front.getType());
        int pages = Math.max(1, (products.size() + 44) / 45);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        List<Product> shown = List.copyOf(products.subList(page * 45, Math.min(products.size(), (page + 1) * 45)));
        ((View) inventory.getHolder()).setProducts(shown);
        ((View) inventory.getHolder()).setShopPage(page);
        for (int i = 0; i < shown.size(); i++) {
            Product product = shown.get(i);
            String action = product.isSell() ? "Parduoti" : "Pirkti";
            double price = plugin.getFronts().price(front, product);
            ItemStack details = Text.icon(product.getMaterial(), "&d&l" + product.getName(),
                    "&8&m────────────────────────", "&8" + front.getType().getDisplay().toUpperCase(java.util.Locale.ROOT), "",
                    "&7" + product.getDescription(), "", "&dPažanga", "&7Prekybai reikia valdyti šį fortą.",
                    "&7NPC: &f" + front.getType().getNpc(), "", "&dAtlygis",
                    "&7Kiekis: &f" + product.getAmount(), "&7" + (product.isSell() ? "Gauni" : "Kaina") + ": &f" + (price > 0 ? Text.money(price) + " smaragdų" : "Išjungta"),
                    "&7Valiuta: &fSmaragdai / smaragdų blokai", "",
                    trading ? "&d» &fSpustelk: " + action.toLowerCase(java.util.Locale.ROOT) : "&d» &f" + action + " galima tik pas NPC",
                    trading ? "&7Vienas paspaudimas — vienas prekių rinkinys." : "&7Šis langas skirtas tik peržiūrai.",
                    "&7Shift + paspaudimas ant NPC: kontraktai.", "&8&m────────────────────────");
            ItemStack display = plugin.getItems().create(product);
            org.bukkit.inventory.meta.ItemMeta meta = display.getItemMeta();
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.addAll(details.getItemMeta().getLore());
            meta.setDisplayName(details.getItemMeta().getDisplayName());
            meta.setLore(lore);
            display.setItemMeta(meta);
            inventory.setItem(i, display);
        }
        if (products.isEmpty()) inventory.setItem(22, Text.icon("BARRIER", "&d&lPrekių nėra", "&7Šis NPC šiuo metu neturi pasiūlymų."));
        inventory.setItem(45, Text.icon("WRITABLE_BOOK", "&d&lProfesijos tiekimo kontraktai",
                "&8&m────────────────────────", "&8ASMENINIAI PROFESIJOS UŽSAKYMAI", "",
                "&7Kiekvienai tavo profesijai po 3 kontraktus.",
                "&7Lengvi, vidutiniai ir sunkūs pristatymai.", "&7Atlygiai: profesijos XP ir smaragdai.",
                "&7Reikia, kad šį fortą valdytų tavo rasė.", "",
                "&d» &fSpustelk pasirinkti kontraktą", "&8&m────────────────────────"));
        inventory.setItem(46, Text.icon("CHEST", "&d&lArsenalo dėžė", "&7Reikia valdyti &fvisus 3 fortus&7.", "&d» &fSpustelk atsiimti į arsenalą"));
        inventory.setItem(47, Text.icon("BARREL", "&d&lRasės arsenalas", "&d» &fSpustelk peržiūrėti"));
        inventory.setItem(50, Text.icon("BOOK", "&d&lAsmeniniai profesijų kontraktai", "&7Po 3 užduotis kiekvienai pasirinktai profesijai.", "&d» &fPeržiūrėti užduotis ir atsiimti atlygį"));
        if (page > 0) inventory.setItem(48, Text.icon("ARROW", "&d» &fAnkstesnis puslapis"));
        inventory.setItem(51, Text.icon("PAPER", "&d&lPuslapis " + (page + 1) + " / " + pages));
        if (page + 1 < pages) inventory.setItem(52, Text.icon("ARROW", "&d» &fKitas puslapis"));
        inventory.setItem(53, Text.icon("ARROW", "&d» &fVisi fortai"));
        player.openInventory(inventory);
    }

    public void contracts(Player player, Front selected) {
        contracts(player, selected, 0);
    }

    private void contracts(Player player, Front selected, int requestedPage) {
        Inventory inventory = create(player, "contracts", selected == null ? null : selected.getType(), 54, "&5✦ &fProfesijų kontraktai");
        View view = (View) inventory.getHolder();
        List<PlayerContracts.Offer> offers = new ArrayList<>();
        for (FrontType type : FrontType.values()) {
            if (selected != null && selected.getType() != type) continue;
            offers.addAll(plugin.getContracts().offers(player, type));
        }
        int pages = Math.max(1, (offers.size() + 44) / 45);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        view.setContractPage(page);
        view.setContractOffers(List.copyOf(offers));
        for (int i = page * 45; i < Math.min(offers.size(), (page + 1) * 45); i++) {
            PlayerContracts.Offer offer = offers.get(i);
            String icon = offer.supplies().get(0).getType().name();
            inventory.setItem(i % 45, Text.icon(icon, "&d&l" + offer.getName(), plugin.getContracts().description(player, offer)));
        }
        if (offers.isEmpty()) inventory.setItem(22, Text.icon("BARRIER", "&d&lKontraktų nėra",
                "&7Pasirink profesiją profesijų papildinyje.", "&7Tavo rasė turi valdyti atitinkamą fortą.",
                "&7Kitų profesijų kontraktai tau nerodomi.", "&7Įvykdytus kontraktus pakeis naujo ciklo užsakymai.",
                "&7Kitas ciklas po: &f" + Text.time(plugin.getFronts().nextContractSeconds())));
        if (page > 0) inventory.setItem(45, Text.icon("ARROW", "&d» &fAnkstesnis puslapis"));
        inventory.setItem(46, Text.icon("PAPER", "&d&lPuslapis " + (page + 1) + " / " + pages,
                "&7Rodomos tik tavo profesijų užduotys.", "&7Tik rasės valdomi fortai."));
        inventory.setItem(48, Text.icon("CLOCK", "&d&lKontraktų taisyklės",
                "&7Po 3 atsitiktinius kontraktus profesijai kiekviename forte.",
                "&7Vienas lengvas, vienas vidutinis ir vienas sunkus.",
                "&7Lengvas: &f130–195 XP&7; vidutinis: &f390–585 XP&7.", "&7Sunkus: &f975–1462 XP&7.",
                "&7XP skiriami tik kontrakto profesijai.", "&7Kiekvieną gali įvykdyti kartą per ciklą.",
                "&7Įvykdytas kontraktas dingsta iš sąrašo.",
                "&7Ciklas: &f" + Text.time(plugin.getFronts().contractSeconds()),
                "&7Daiktus pristatyk prie nurodyto forto NPC.",
                "&7Kiekvieną ciklą užsakymai parenkami atsitiktinai.",
                "&7Kituose cikluose kontraktai gali kartotis."));
        if (page + 1 < pages) inventory.setItem(50, Text.icon("ARROW", "&d» &fKitas puslapis"));
        inventory.setItem(53, Text.icon("ARROW", "&d» &fVisi fortai"));
        player.openInventory(inventory);
    }

    public void arsenal(Player player) {
        String race = plugin.getRaces().race(player);
        if (race == null) { Text.send(plugin, player, "&d! &7Nepriklausai rasei."); return; }
        Inventory inventory = create(player, "arsenal", null, 54, "&5✦ &fRasės arsenalas");
        for (int slot = 0; slot < 45; slot++) inventory.setItem(slot, null);
        List<ItemStack> items = plugin.getFronts().account(race).getArsenal();
        for (int i = 0; i < Math.min(45, items.size()); i++) inventory.setItem(i, items.get(i).clone());
        inventory.setItem(45, Text.icon("HOPPER", "&d&lĮdėti laikomą daiktą", "&7Įdedamas visas pagrindinės rankos daiktas.", "&d» &fSpustelk įdėti"));
        inventory.setItem(48, Text.icon("PAPER", "&d&lArsenalo tvarka", "&7Reikia vienu metu valdyti visus 3 fortus.", "&7Visi rasės nariai gali įdėti daiktus.", "&7Pasiimti iš arsenalo gali vadai.",
                "&7Praradus fortą, daiktai išsaugomi,", "&7bet prieiga užrakinama iki fortų atgavimo."));
        inventory.setItem(53, Text.icon("ARROW", "&d» &fVisi fortai"));
        player.openInventory(inventory);
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof View view)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0
                || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        if (!event.isLeftClick() && !event.isRightClick()) return;
        if (!valid(player, view)) { later(player::closeInventory); return; }
        int slot = event.getRawSlot();
        if (view.getKind().equals("overview")) {
            int index = 0;
            for (FrontType type : FrontType.values()) {
                if (slot == FRONT_SLOTS[index++]) { later(() -> shop(player, plugin.getFronts().get(type))); return; }
            }
            if (slot == 31) later(() -> arsenal(player));
            if (slot == 32) {
                plugin.getFronts().claimSupply(player);
                later(() -> overview(player));
            }
            if (slot == 28) later(() -> contracts(player, null));
            if (slot == 35 && player.hasPermission("eldoriafronts.admin")) later(() -> plugin.getAdminMenus().home(player));
        } else if (view.getKind().equals("shop") || view.getKind().equals("npc-shop")) {
            Front front = plugin.getFronts().get(view.getType());
            boolean trading = view.getKind().equals("npc-shop");
            int productIndex = slot;
            if (productIndex >= 0 && productIndex < view.getProducts().size()) {
                if (trading) {
                    plugin.getFronts().trade(player, front, view.getProducts().get(productIndex), 1, false);
                    later(() -> shop(player, front, true, view.getShopPage()));
                } else Text.send(plugin, player, "&7Norėdamas pirkti ar parduoti, prieik ir paspausk forto NPC.");
                return;
            }
            if (slot == 45) {
                later(() -> contracts(player, front));
            } else if (slot == 46) {
                plugin.getFronts().claimSupply(player);
                later(() -> shop(player, front, trading, view.getShopPage()));
            } else if (slot == 47) later(() -> arsenal(player));
            else if (slot == 48 && view.getShopPage() > 0) later(() -> shop(player, front, trading, view.getShopPage() - 1));
            else if (slot == 50) later(() -> contracts(player, front));
            else if (slot == 52 && (view.getShopPage() + 1) * 45 < Catalog.products(front.getType()).size())
                later(() -> shop(player, front, trading, view.getShopPage() + 1));
            else if (slot == 53) later(() -> overview(player));
        } else if (view.getKind().equals("contracts")) {
            if (slot == 53) { later(() -> overview(player)); return; }
            if (!Objects.equals(view.getContractCycle(), plugin.getContracts().cycle())) {
                later(() -> contracts(player, view.getType() == null ? null : plugin.getFronts().get(view.getType())));
                return;
            }
            Front selected = view.getType() == null ? null : plugin.getFronts().get(view.getType());
            if (slot == 45 && view.getContractPage() > 0) {
                later(() -> contracts(player, selected, view.getContractPage() - 1));
                return;
            }
            if (slot == 50 && (view.getContractPage() + 1) * 45 < view.getContractOffers().size()) {
                later(() -> contracts(player, selected, view.getContractPage() + 1));
                return;
            }
            int offerIndex = view.getContractPage() * 45 + slot;
            if (slot < 45 && offerIndex < view.getContractOffers().size()) {
                PlayerContracts.Offer offer = view.getContractOffers().get(offerIndex);
                plugin.getContracts().submit(player, plugin.getFronts().get(offer.getType()), offer.getId(), view.getContractCycle());
                later(() -> contracts(player, selected, view.getContractPage()));
            }
        } else if (view.getKind().equals("arsenal")) {
            if (slot < 45) {
                plugin.getFronts().takeArsenal(player, view.getRace(), slot, event.getCurrentItem());
                later(() -> arsenal(player));
            } else if (slot == 45) {
                plugin.getFronts().depositArsenal(player);
                later(() -> arsenal(player));
            } else if (slot == 53) later(() -> overview(player));
        }
    }

    private void later(Runnable runnable) { Bukkit.getScheduler().runTask(plugin, runnable); }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    private boolean valid(Player player, View view) {
        if (view.getKind().equals("overview")) return true;
        if (!Objects.equals(view.getRace(), plugin.getRaces().race(player))) return false;
        if (view.getKind().equals("npc-shop")) return plugin.getFronts().access(player, plugin.getFronts().get(view.getType()));
        return true;
    }

    public void closeInvalid() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof View view && !valid(player, view)) player.closeInventory();
        }
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) if (player.getOpenInventory().getTopInventory().getHolder() instanceof View) player.closeInventory();
        if (plugin.getTrades() != null) plugin.getTrades().closeAll();
    }
}