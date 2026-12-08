package lt.eldoria.fronts;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class NativeTrades implements Listener {
    private final EldoriaFronts plugin;
    private final Map<UUID, UUID> sessions = new HashMap<>();

    public NativeTrades(EldoriaFronts plugin) { this.plugin = plugin; }

    public void open(Player player, Villager villager, Front front) {
        if (!plugin.getFronts().access(player, front) || !villager.isValid()
                || !villager.getUniqueId().equals(front.getNpcId())) {
            plugin.getFronts().denied(player);
            return;
        }
        if (villager.isTrading() && villager.getTrader() != player) {
            Text.send(plugin, player, "&7NPC šiuo metu prekiauja su kitu žaidėju.");
            return;
        }
        player.closeInventory();
        List<MerchantRecipe> recipes = new ArrayList<>();
        for (Product product : Catalog.products(front.getType())) {
            int price = (int) plugin.getFronts().price(front, product);
            ItemStack goods = plugin.getItems().create(product);
            if (price < 1 || price > 1152 || goods.getAmount() > goods.getMaxStackSize()) continue;
            List<ItemStack> ingredients = new ArrayList<>();
            ItemStack result;
            if (product.isSell()) {
                if (price <= 64) result = stack("EMERALD", price);
                else if (price % 9 == 0 && price / 9 <= 64) result = stack("EMERALD_BLOCK", price / 9);
                else continue;
                ingredients.add(goods);
            } else {
                result = goods;
                if (price <= 64) ingredients.add(stack("EMERALD", price));
                else {
                    int blocks = price / 9;
                    int remainder = price % 9;
                    if (blocks > 64 && remainder != 0) continue;
                    ingredients.add(stack("EMERALD_BLOCK", Math.min(64, blocks)));
                    if (blocks > 64) ingredients.add(stack("EMERALD_BLOCK", blocks - 64));
                    else if (remainder > 0) ingredients.add(stack("EMERALD", remainder));
                }
            }
            MerchantRecipe recipe = new MerchantRecipe(result, 0, Integer.MAX_VALUE, false, 0, 0.0f);
            recipe.setIngredients(ingredients);
            recipe.setDemand(0);
            recipe.setSpecialPrice(0);
            recipe.setIgnoreDiscounts(true);
            recipes.add(recipe);
        }
        if (recipes.isEmpty()) {
            Text.send(plugin, player, "&7NPC šiuo metu neturi prieinamų pasiūlymų.");
            return;
        }
        villager.setRecipes(recipes);
        sessions.put(player.getUniqueId(), villager.getUniqueId());
        player.openMerchant(villager, false);
        if (!(player.getOpenInventory().getTopInventory() instanceof MerchantInventory inventory)
                || inventory.getMerchant() != villager) sessions.remove(player.getUniqueId());
    }

    private ItemStack stack(String material, int amount) {
        ItemStack item = Text.material(material);
        item.setAmount(amount);
        return item;
    }

    public boolean valid(Player player, Villager villager, Front front) {
        return villager.isValid() && villager.getUniqueId().equals(front.getNpcId())
                && villager.getUniqueId().equals(sessions.get(player.getUniqueId()))
                && plugin.getFronts().access(player, front);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void opening(InventoryOpenEvent event) {
        if (!(event.getInventory() instanceof MerchantInventory inventory)
                || !(inventory.getMerchant() instanceof Villager villager)
                || !(event.getPlayer() instanceof Player player)) return;
        Front front = plugin.getFronts().npc(villager);
        if (front != null && !valid(player, villager, front)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory() instanceof MerchantInventory inventory)
                || !(inventory.getMerchant() instanceof Villager villager)
                || !(event.getWhoClicked() instanceof Player player)) return;
        Front front = plugin.getFronts().npc(villager);
        if (front != null && !valid(player, villager, front)) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
        }
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        if (event.getInventory() instanceof MerchantInventory inventory
                && inventory.getMerchant() instanceof Villager villager) {
            sessions.remove(event.getPlayer().getUniqueId(), villager.getUniqueId());
        }
    }

    public void closeInvalid() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!(player.getOpenInventory().getTopInventory() instanceof MerchantInventory inventory)
                    || !(inventory.getMerchant() instanceof Villager villager)) continue;
            Front front = plugin.getFronts().npc(villager);
            if (front != null && !valid(player, villager, front)) player.closeInventory();
        }
    }

    public void closeAll() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.closeInventory();
        }
        sessions.clear();
    }
}