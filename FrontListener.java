package lt.eldoria.fronts;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.entity.VillagerCareerChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MerchantInventory;

public final class FrontListener implements Listener {
    private final EldoriaFronts plugin;

    public FrontListener(EldoriaFronts plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void npcClick(PlayerInteractEntityEvent event) {
        Front front = plugin.getFronts().npc(event.getRightClicked());
        if (front == null) {
            if (!event.isCancelled() && event.getRightClicked() instanceof Villager
                    && !plugin.getRaces().merchant(event.getPlayer())) {
                event.setCancelled(true);
                if (event.getHand() == EquipmentSlot.HAND) professionDenied(event.getPlayer());
            }
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!plugin.getFronts().access(event.getPlayer(), front)) { plugin.getFronts().denied(event.getPlayer()); return; }
        if (!(event.getRightClicked() instanceof Villager)) return;
        Player player = event.getPlayer();
        boolean contracts = player.isSneaking();
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (!plugin.getFronts().access(player, front)) { plugin.getFronts().denied(player); return; }
            if (contracts) plugin.getMenus().contracts(player, front);
            else plugin.getMenus().npcShop(player, front);
        });
    }

    private void professionDenied(Player player) {
        Text.send(plugin, player, "&8🔒 &7Prekybai su šiuo villageriu reikalinga &fPrekeivio &7profesija.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void damage(EntityDamageEvent event) {
        if (plugin.getFronts().npc(event.getEntity()) != null) { event.setCancelled(true); return; }
        if (!(event instanceof EntityDamageByEntityEvent damage) || !(damage.getEntity() instanceof Player victim)) return;
        Entity source = damage.getDamager();
        Player attacker = source instanceof Player player ? player
                : source instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter ? shooter : null;
        if (attacker == null || plugin.getFronts().at(victim.getLocation()) == null) return;
        String first = plugin.getRaces().race(attacker);
        String second = plugin.getRaces().race(victim);
        if (first != null && first.equals(second)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void teleport(EntityTeleportEvent event) { if (plugin.getFronts().npc(event.getEntity()) != null) event.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void transform(EntityTransformEvent event) { if (plugin.getFronts().npc(event.getEntity()) != null) event.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void career(VillagerCareerChangeEvent event) { if (plugin.getFronts().npc(event.getEntity()) != null) event.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void trade(VillagerAcquireTradeEvent event) { if (plugin.getFronts().npc(event.getEntity()) != null) event.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void merchant(InventoryOpenEvent event) {
        if (!(event.getInventory() instanceof MerchantInventory inventory)
                || !(inventory.getMerchant() instanceof Entity entity)) return;
        if (plugin.getFronts().npc(entity) != null) {
            event.setCancelled(true);
            return;
        }
        if (entity instanceof Villager && event.getPlayer() instanceof Player player
                && !plugin.getRaces().merchant(player)) {
            event.setCancelled(true);
            professionDenied(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void merchantClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory() instanceof MerchantInventory inventory)
                || !(inventory.getMerchant() instanceof Villager villager)
                || !(event.getWhoClicked() instanceof Player player)) return;
        if (plugin.getFronts().npc(villager) != null) {
            event.setCancelled(true);
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
            return;
        }
        if (!plugin.getRaces().merchant(player)) {
            event.setCancelled(true);
            professionDenied(player);
        }
    }
}