package lt.eldoria.fronts;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BrewingStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.persistence.PersistentDataType;

public final class FortAccess implements Listener {
    private final EldoriaFronts plugin;
    private final NamespacedKey brewerKey;

    public FortAccess(EldoriaFronts plugin) {
        this.plugin = plugin;
        brewerKey = new NamespacedKey(plugin, "fort_brewer");
    }

    public boolean anvil(Player player) {
        return plugin.getFronts().owns(player, plugin.getFronts().get(FrontType.KALVYSTES));
    }

    public boolean fishing(Player player) {
        return plugin.getFronts().owns(player, plugin.getFronts().get(FrontType.UOSTO));
    }

    public boolean brewing(Player player) {
        return plugin.getRaces().alchemist(player) || brewingBonus(player);
    }

    public boolean brewingBonus(Player player) {
        Front front = plugin.getFronts().get(FrontType.MAGIJOS);
        return plugin.getRaces().wizard(player) && plugin.getFronts().owns(player, front) && front.isBrewingUnlocked();
    }

    public boolean enchanting(Player player) {
        return plugin.getRaces().wizard(player) || enchantingBonus(player);
    }

    public boolean enchantingBonus(Player player) {
        Front front = plugin.getFronts().get(FrontType.MAGIJOS);
        return plugin.getRaces().alchemist(player) && plugin.getFronts().owns(player, front) && front.isEnchantingUnlocked();
    }

    private String denial(Player player, Inventory inventory) {
        return switch (inventory.getType()) {
            case ANVIL -> anvil(player) ? null : "Anviliui naudoti tavo rasė turi valdyti Kalvystės fortą.";
            case BREWING -> brewing(player) ? null : "Potionus gamina Eliksyrininkas. Būrėjui papildomai reikia jo rasės valdomo Magijos forto bonuso.";
            case ENCHANTING -> enchanting(player) ? null : "Užbūrimo stalą naudoja Būrėjas. Eliksyrininkui papildomai reikia jo rasės valdomo Magijos forto bonuso.";
            default -> null;
        };
    }

    private void denied(Player player, String message) { Text.send(plugin, player, "&d! &7" + message); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void interact(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        String material = event.getClickedBlock().getType().name();
        String message = null;
        if ((material.equals("ANVIL") || material.equals("CHIPPED_ANVIL") || material.equals("DAMAGED_ANVIL")) && !anvil(event.getPlayer()))
            message = "Anviliui naudoti tavo rasė turi valdyti Kalvystės fortą.";
        else if (material.equals("BREWING_STAND") && !brewing(event.getPlayer()))
            message = "Potionus gamina Eliksyrininkas. Būrėjui papildomai reikia jo rasės valdomo Magijos forto bonuso.";
        else if ((material.equals("ENCHANTING_TABLE") || material.equals("ENCHANTMENT_TABLE")) && !enchanting(event.getPlayer()))
            message = "Užbūrimo stalą naudoja Būrėjas. Eliksyrininkui papildomai reikia jo rasės valdomo Magijos forto bonuso.";
        if (message == null) return;
        event.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        if (event.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) denied(event.getPlayer(), message);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void open(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        String message = denial(player, event.getInventory());
        if (message != null) { event.setCancelled(true); denied(player, message); }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        String message = denial(player, top);
        if (message != null) {
            event.setCancelled(true);
            denied(player, message);
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void trackClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && event.getView().getTopInventory().getType() == InventoryType.BREWING)
            remember(player, event.getView().getTopInventory());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String message = denial(player, event.getView().getTopInventory());
        if (message != null) { event.setCancelled(true); denied(player, message); }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void trackDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && event.getView().getTopInventory().getType() == InventoryType.BREWING)
            remember(player, event.getView().getTopInventory());
    }

    private void remember(Player player, Inventory inventory) {
        if (!brewing(player) || !(inventory.getHolder() instanceof BrewingStand stand)) return;
        if (!(stand.getBlock().getState() instanceof BrewingStand current)) return;
        current.getPersistentDataContainer().set(brewerKey, PersistentDataType.STRING, player.getUniqueId().toString());
        current.update();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void brew(BrewEvent event) {
        Player brewer = brewer(event);
        if (brewer == null || !brewing(brewer)) event.setCancelled(true);
    }

    public Player brewer(BrewEvent event) {
        String id = event.getBlock().getState() instanceof BrewingStand stand
                ? stand.getPersistentDataContainer().get(brewerKey, PersistentDataType.STRING) : null;
        if (id != null) {
            try { return Bukkit.getPlayer(java.util.UUID.fromString(id)); }
            catch (IllegalArgumentException ignored) { }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void enchant(EnchantItemEvent event) {
        if (enchanting(event.getEnchanter())) return;
        event.setCancelled(true);
        denied(event.getEnchanter(), "Užkeikimui reikia Būrėjo profesijos arba Eliksyrininko profesijos su Magijos forto bonusu.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void fish(PlayerFishEvent event) {
        if (fishing(event.getPlayer())) return;
        event.setCancelled(true);
        event.getHook().remove();
        denied(event.getPlayer(), "Žvejoti galima tik tavo rasei valdant Uosto fortą.");
    }

    public void closeInvalid() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            String message = denial(player, player.getOpenInventory().getTopInventory());
            if (message == null) continue;
            player.closeInventory();
            denied(player, message);
        }
    }
}