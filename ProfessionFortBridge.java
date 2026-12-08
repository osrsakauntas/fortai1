package lt.eldoria.fronts;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

public final class ProfessionFortBridge implements Listener {
    private final EldoriaFronts plugin;
    private final Map<RegisteredListener, RegisteredListener> originals = new IdentityHashMap<>();
    private final Map<RegisteredListener, HandlerList> lists = new IdentityHashMap<>();

    public ProfessionFortBridge(EldoriaFronts plugin) {
        this.plugin = plugin;
    }

    public void connect() {
        Plugin professions = Bukkit.getPluginManager().getPlugin("Professions");
        if (professions == null || !professions.isEnabled()) return;
        for (HandlerList handlers : new HandlerList[]{PlayerInteractEvent.getHandlerList(), InventoryOpenEvent.getHandlerList(),
                InventoryClickEvent.getHandlerList(), InventoryDragEvent.getHandlerList(), BrewEvent.getHandlerList(),
                PrepareItemEnchantEvent.getHandlerList(), EnchantItemEvent.getHandlerList()}) {
            for (RegisteredListener original : handlers.getRegisteredListeners()) {
                if (originals.containsKey(original) || original.getPlugin() != professions
                        || !original.getListener().getClass().getName().equals("com.server.professions.listener.ProfessionActivityListener")) continue;
                // Skip only Professions' conflicting restriction for an active cross-profession bonus; never uncancel protection events.
                RegisteredListener replacement = new RegisteredListener(original.getListener(),
                        (listener, event) -> original.callEvent(event), original.getPriority(), professions, original.isIgnoringCancelled()) {
                    @Override
                    public void callEvent(Event event) throws EventException {
                        if (!bonusApplies(event)) super.callEvent(event);
                    }
                };
                handlers.unregister(original);
                handlers.register(replacement);
                originals.put(replacement, original);
                lists.put(replacement, handlers);
            }
        }
    }

    @EventHandler
    public void enabled(PluginEnableEvent event) {
        if (event.getPlugin().getName().equals("Professions")) connect();
    }

    private boolean bonusApplies(Event event) {
        if (event instanceof PlayerInteractEvent interact) {
            if (interact.getAction() != Action.RIGHT_CLICK_BLOCK || interact.getClickedBlock() == null) return false;
            String material = interact.getClickedBlock().getType().name();
            if (material.equals("BREWING_STAND")) return brewingBonus(interact.getPlayer());
            if (material.equals("ENCHANTING_TABLE") || material.equals("ENCHANTMENT_TABLE")) return enchantingBonus(interact.getPlayer());
        } else if (event instanceof InventoryOpenEvent open && open.getPlayer() instanceof Player player) {
            return inventoryBonus(player, open.getInventory());
        } else if (event instanceof InventoryClickEvent click && click.getWhoClicked() instanceof Player player) {
            return inventoryBonus(player, click.getView().getTopInventory());
        } else if (event instanceof InventoryDragEvent drag && drag.getWhoClicked() instanceof Player player) {
            return inventoryBonus(player, drag.getView().getTopInventory());
        } else if (event instanceof PrepareItemEnchantEvent prepare) {
            return enchantingBonus(prepare.getEnchanter());
        } else if (event instanceof EnchantItemEvent enchant) {
            return enchantingBonus(enchant.getEnchanter());
        } else if (event instanceof BrewEvent brew) {
            Player brewer = plugin.getFortAccess().brewer(brew);
            return brewer != null && brewingBonus(brewer);
        }
        return false;
    }

    private boolean inventoryBonus(Player player, Inventory inventory) {
        return inventory.getType() == InventoryType.BREWING && brewingBonus(player)
                || inventory.getType() == InventoryType.ENCHANTING && enchantingBonus(player);
    }

    private boolean brewingBonus(Player player) {
        return !plugin.getRaces().alchemist(player) && plugin.getFortAccess().brewingBonus(player);
    }

    private boolean enchantingBonus(Player player) {
        return !plugin.getRaces().wizard(player) && plugin.getFortAccess().enchantingBonus(player);
    }

    public void close() {
        for (RegisteredListener replacement : new ArrayList<>(originals.keySet())) {
            HandlerList handlers = lists.get(replacement);
            if (!Arrays.asList(handlers.getRegisteredListeners()).contains(replacement)) continue;
            handlers.unregister(replacement);
            RegisteredListener original = originals.get(replacement);
            if (original.getPlugin().isEnabled()) handlers.register(original);
        }
        originals.clear();
        lists.clear();
    }
}