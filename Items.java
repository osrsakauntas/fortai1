package lt.eldoria.fronts;

import com.cryptomorin.xseries.XAttribute;
import com.cryptomorin.xseries.XItemFlag;
import com.cryptomorin.xseries.XPotion;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Boss;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class Items implements Listener {
    private final EldoriaFronts plugin;
    private final NamespacedKey kindKey;

    public Items(EldoriaFronts plugin) {
        this.plugin = plugin;
        kindKey = key("item_kind");
    }

    private NamespacedKey key(String name) { return new NamespacedKey(plugin, name); }

    public String kind(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return "";
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(kindKey, PersistentDataType.STRING, "");
    }

    public ItemStack create(Product product) {
        ItemStack configured = Catalog.template(product);
        if (configured != null) return configured;
        ItemStack item = Text.material(product.getMaterial());
        item.setAmount(product.getAmount());
        if (product.getKind().isEmpty()) return item;
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(Text.color("&d&l" + product.getName()));
        List<String> lore = new ArrayList<>(List.of(
                "&8&m────────────────────────", "&8ELDORIA • IŠSKIRTINĖ PREKĖ", "",
                "&7" + product.getDescription(), ""));
        if (product.getKind().startsWith("book_")) {
            lore.add("&d» &fGinklą / šarvą laikyk kitoje rankoje.");
            lore.add("&7Knygą naudok dešiniuoju mygtuku.");
        } else if (List.of("repair", "polish", "reinforcement", "upgrade", "protection").contains(product.getKind())) {
            lore.add("&d» &fTobulinamą daiktą laikyk kitoje rankoje.");
            lore.add("&7Naudok dešiniuoju pelės mygtuku.");
        } else if (product.getKind().startsWith("potion_") || product.getKind().equals("elixir")) {
            lore.add("&d» &fIšgerk, kad gautum poveikį.");
        } else {
            lore.add("&d» &fNaudok dešiniuoju pelės mygtuku.");
        }
        lore.add("&8&m────────────────────────");
        meta.setLore(lore.stream().map(Text::color).toList());
        meta.getPersistentDataContainer().set(kindKey, PersistentDataType.STRING, product.getKind());
        if (meta instanceof PotionMeta potion) {
            potion.setColor(Color.fromRGB(194, 117, 177));
            switch (product.getKind()) {
                case "potion_healing" -> potion(potion, "INSTANT_HEALTH", 1, 1);
                case "potion_swiftness" -> potion(potion, "SPEED", 3600, 1);
                case "potion_resistance" -> potion(potion, "RESISTANCE", 3600, 0);
                case "potion_regeneration" -> potion(potion, "REGENERATION", 900, 1);
                default -> { }
            }
        }
        XItemFlag.of("HIDE_ATTRIBUTES").ifPresent(flag -> flag.set(meta));
        item.setItemMeta(meta);
        return item;
    }

    private void potion(PotionMeta meta, String name, int ticks, int amplifier) {
        XPotion.matchXPotion(name).map(effect -> effect.buildPotionEffect(ticks, amplifier))
                .ifPresent(effect -> meta.addCustomEffect(effect, true));
    }

    private void effect(Player player, String name, int ticks, int amplifier) {
        XPotion.matchXPotion(name).map(type -> type.buildPotionEffect(ticks, amplifier)).ifPresent(player::addPotionEffect);
    }

    public List<ItemStack> bundle(Product product, int quantity) {
        ItemStack template = create(product);
        int left = product.getAmount() * quantity;
        List<ItemStack> result = new ArrayList<>();
        while (left > 0) {
            ItemStack stack = template.clone();
            int amount = Math.min(left, stack.getMaxStackSize());
            stack.setAmount(amount);
            result.add(stack);
            left -= amount;
        }
        return result;
    }

    @EventHandler
    public void use(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        String kind = kind(held);
        if (kind.isEmpty() || kind.startsWith("potion_") || kind.equals("elixir")) return;
        event.setCancelled(true);
        if (kind.startsWith("book_")) {
            applyBook(player, kind.substring(5));
            return;
        }
        switch (kind) {
            case "repair", "polish", "reinforcement", "upgrade", "protection" -> improve(player, kind);
            case "essence" -> {
                effect(player, "STRENGTH", 6000, 0);
                effect(player, "SPEED", 6000, 0);
                consumeMain(player);
                Text.send(plugin, player, "&d✓ &7Alchemist Essence veiks 5 minutes.");
            }
            case "supply" -> openSupply(player);
            case "contract" -> {
                String race = plugin.getRaces().race(player);
                if (race == null) { Text.send(plugin, player, "&d! &7Nepriklausai rasei."); return; }
                RaceAccount account = plugin.getFronts().account(race);
                if (account.isContractBoost()) { Text.send(plugin, player, "&7Rasė jau turi aktyvų prekybininko kontraktą."); return; }
                account.setContractBoost(true);
                consumeMain(player);
                plugin.getFronts().save();
                Text.send(plugin, player, "&d✓ &7Kitas įvykdytas rasės tiekimo kontraktas duos &f25% &7daugiau smaragdų.");
            }
            case "mythic", "ancient" -> Text.send(plugin, player, "&7Šis išteklius naudojamas kartu su &fLegendary Upgrade Stone&7.");
            default -> { }
        }
    }

    private boolean weapon(ItemStack item) {
        String name = item.getType().name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE") || name.equals("TRIDENT") || name.equals("MACE");
    }

    private boolean armor(ItemStack item) {
        String name = item.getType().name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    private void applyBook(Player player, String enchant) {
        ItemStack target = player.getInventory().getItemInOffHand();
        boolean phoenix = enchant.equals("phoenix");
        if (target.getAmount() != 1 || (phoenix ? !armor(target) : !weapon(target))) {
            Text.send(plugin, player, "&d! &7Kitoje rankoje laikyk " + (phoenix ? "vieną šarvo dalį." : "vieną artimos kovos ginklą."));
            return;
        }
        if (enchanted(target, enchant)) { Text.send(plugin, player, "&7Šis daiktas jau turi tokį užkeikimą."); return; }
        ItemMeta meta = target.getItemMeta();
        meta.getPersistentDataContainer().set(key("enchant_" + enchant), PersistentDataType.INTEGER, enchant.equals("vampire") ? 2 : 1);
        Product book = Catalog.kind("book_" + enchant);
        appendLore(meta, "&d✦ " + book.getName());
        target.setItemMeta(meta);
        player.getInventory().setItemInOffHand(target);
        consumeMain(player);
        Text.send(plugin, player, "&d✓ &7Pritaikytas užkeikimas: &f" + book.getName());
    }

    private void improve(Player player, String kind) {
        ItemStack target = player.getInventory().getItemInOffHand();
        if (target.getAmount() != 1 || !(target.getItemMeta() instanceof Damageable meta) || target.getType().getMaxDurability() <= 0) {
            Text.send(plugin, player, "&d! &7Kitoje rankoje laikyk vieną patvarumą turintį daiktą.");
            return;
        }
        long until = System.currentTimeMillis() + Math.max(1, plugin.getConfig().getInt("smith-buff-seconds", 900)) * 1000L;
        switch (kind) {
            case "repair" -> {
                if (meta.getDamage() == 0) { Text.send(plugin, player, "&7Daiktas jau visiškai sutaisytas."); return; }
                meta.setDamage(0);
            }
            case "polish" -> {
                if (!weapon(target)) { Text.send(plugin, player, "&7Weapon Polish skirtas artimos kovos ginklui."); return; }
                meta.getPersistentDataContainer().set(key("polish_until"), PersistentDataType.LONG, until);
            }
            case "reinforcement" -> {
                if (!armor(target)) { Text.send(plugin, player, "&7Armor Reinforcement skirtas šarvams."); return; }
                meta.getPersistentDataContainer().set(key("reinforcement_until"), PersistentDataType.LONG, until);
            }
            case "upgrade" -> {
                if (!weapon(target) && !armor(target)) { Text.send(plugin, player, "&7Tobulinti galima kovinį ginklą arba šarvą."); return; }
                if (number(target, "upgraded") > 0) { Text.send(plugin, player, "&7Daiktas jau turi legendinį patobulinimą."); return; }
                if (countKind(player, "mythic") < 1 || countKind(player, "ancient") < 1) {
                    Text.send(plugin, player, "&d! &7Papildomai reikia &f1 Mythic Ore &7ir &f1 Ancient Crystal &7inventoriuje.");
                    return;
                }
                removeKind(player, "mythic");
                removeKind(player, "ancient");
                meta.getPersistentDataContainer().set(key("upgraded"), PersistentDataType.INTEGER, 1);
                appendLore(meta, "&d✦ Legendinis patobulinimas");
            }
            case "protection" -> {
                if (number(target, "protection") > 0) { Text.send(plugin, player, "&7Daiktas jau apsaugotas rune."); return; }
                meta.getPersistentDataContainer().set(key("protection"), PersistentDataType.INTEGER, 1);
                appendLore(meta, "&d✦ Rune of Protection");
            }
            default -> { return; }
        }
        target.setItemMeta(meta);
        player.getInventory().setItemInOffHand(target);
        consumeMain(player);
        Text.send(plugin, player, "&d✓ &7Daiktas sėkmingai patobulintas.");
    }

    private void appendLore(ItemMeta meta, String line) {
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        lore.add(Text.color(line));
        meta.setLore(lore);
    }

    private int number(ItemStack item, String name) {
        return item == null || !item.hasItemMeta() ? 0 : item.getItemMeta().getPersistentDataContainer().getOrDefault(key(name), PersistentDataType.INTEGER, 0);
    }

    private long timestamp(ItemStack item, String name) {
        return item == null || !item.hasItemMeta() ? 0 : item.getItemMeta().getPersistentDataContainer().getOrDefault(key(name), PersistentDataType.LONG, 0L);
    }

    private boolean enchanted(ItemStack item, String enchant) { return number(item, "enchant_" + enchant) > 0; }

    private int countKind(Player player, String name) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) if (kind(item).equals(name)) count += item.getAmount();
        return count;
    }

    private void removeKind(Player player, String name) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            if (!kind(contents[i]).equals(name)) continue;
            if (contents[i].getAmount() <= 1) contents[i] = null;
            else contents[i].setAmount(contents[i].getAmount() - 1);
            break;
        }
        player.getInventory().setStorageContents(contents);
    }

    private void consumeMain(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getAmount() <= 1) player.getInventory().setItemInMainHand(null);
        else {
            item.setAmount(item.getAmount() - 1);
            player.getInventory().setItemInMainHand(item);
        }
    }

    public List<ItemStack> supplyContents() {
        List<ItemStack> contents = new ArrayList<>();
        if (plugin.getConfig().isList("supply-contents")) {
            for (Object value : plugin.getConfig().getList("supply-contents", List.of())) {
                if (value instanceof ItemStack item && !item.getType().isAir()) contents.add(item.clone());
            }
            return contents;
        }
        for (String definition : List.of("IRON_INGOT:16", "GOLD_INGOT:8", "DIAMOND:2")) {
            String[] parts = definition.split(":");
            ItemStack item = Text.material(parts[0]);
            item.setAmount(Integer.parseInt(parts[1]));
            contents.add(item);
        }
        return contents;
    }

    private void openSupply(Player player) {
        if (!plugin.getFronts().canUseArsenal(player)) { plugin.getFronts().arsenalDenied(player); return; }
        List<ItemStack> contents = supplyContents();
        if (!Text.room(player, contents)) { Text.send(plugin, player, "&d! &7Atlaisvink vietos inventoriuje."); return; }
        consumeMain(player);
        for (ItemStack item : contents) player.getInventory().addItem(item);
        Text.send(plugin, player, "&d✓ &7Arsenalo dėžė atidaryta; jos daiktai pridėti į inventorių.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drink(PlayerItemConsumeEvent event) {
        if (!kind(event.getItem()).equals("elixir")) return;
        effect(event.getPlayer(), "STRENGTH", 2400, 1);
        effect(event.getPlayer(), "RESISTANCE", 2400, 0);
        effect(event.getPlayer(), "REGENERATION", 2400, 0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void attack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity)) return;
        ItemStack weapon = player.getInventory().getItemInMainHand();
        double damage = event.getDamage();
        if (timestamp(weapon, "polish_until") > System.currentTimeMillis()) damage += Math.max(0, plugin.getConfig().getDouble("weapon-polish-damage", 2));
        if (number(weapon, "upgraded") > 0) damage += Math.max(0, plugin.getConfig().getDouble("upgrade-damage", 1));
        if (enchanted(weapon, "berserk") && player.getHealth() <= maxHealth(player) * 0.30) damage *= 1.20;
        if (enchanted(weapon, "titan") && (event.getEntity() instanceof Player || event.getEntity() instanceof Boss)) damage *= 1.25;
        if (enchanted(weapon, "thunder") && chance(0.10)) {
            damage += 3;
            event.getEntity().getWorld().strikeLightningEffect(event.getEntity().getLocation());
        }
        event.setDamage(Math.max(0, damage));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void defend(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        double reduction = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (timestamp(armor, "reinforcement_until") > System.currentTimeMillis()) reduction += Math.max(0, plugin.getConfig().getDouble("reinforcement-reduction", 0.08));
            if (number(armor, "upgraded") > 0) reduction += Math.max(0, plugin.getConfig().getDouble("upgrade-reduction", 0.03));
        }
        if (reduction > 0) event.setDamage(event.getDamage() * (1 - Math.min(0.50, reduction)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void leech(EntityDamageByEntityEvent event) {
        if (event.getFinalDamage() <= 0 || !(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof LivingEntity)) return;
        ItemStack weapon = player.getInventory().getItemInMainHand();
        double heal = 0;
        if (enchanted(weapon, "lifesteal") && chance(0.20)) heal += 1;
        if (enchanted(weapon, "vampire") && chance(0.15)) heal += 2;
        if (heal > 0 && !player.isDead()) player.setHealth(Math.min(maxHealth(player), player.getHealth() + heal));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void phoenix(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.SUICIDE || event.getFinalDamage() < player.getHealth()) return;
        boolean phoenix = false;
        for (ItemStack item : player.getInventory().getArmorContents()) if (enchanted(item, "phoenix")) phoenix = true;
        if (!phoenix) return;
        long until = player.getPersistentDataContainer().getOrDefault(key("phoenix_cooldown"), PersistentDataType.LONG, 0L);
        if (until > System.currentTimeMillis()) return;
        player.getPersistentDataContainer().set(key("phoenix_cooldown"), PersistentDataType.LONG, System.currentTimeMillis() + 1800000L);
        event.setCancelled(true);
        player.setHealth(Math.min(maxHealth(player), 8));
        player.setFireTicks(0);
        player.setNoDamageTicks(100);
        effect(player, "FIRE_RESISTANCE", 200, 0);
        effect(player, "REGENERATION", 100, 1);
        Text.send(plugin, player, "&d✦ &7Phoenix I išgelbėjo tavo gyvybę. Pakartotinai veiks po &f30 min&7.");
    }

    private boolean chance(double probability) { return ThreadLocalRandom.current().nextDouble() < probability; }

    private double maxHealth(Player player) {
        return XAttribute.of("max_health").map(attribute -> player.getAttribute(attribute.get()))
                .map(attribute -> attribute.getValue()).orElse(20.0);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectBreak(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (number(item, "protection") <= 0 || !(item.getItemMeta() instanceof Damageable meta)) return;
        if (meta.getDamage() + event.getDamage() < item.getType().getMaxDurability()) return;
        event.setCancelled(true);
        meta.setDamage(0);
        meta.getPersistentDataContainer().remove(key("protection"));
        if (meta.hasLore()) {
            List<String> lore = new ArrayList<>(meta.getLore());
            lore.remove(Text.color("&d✦ Rune of Protection"));
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        Text.send(plugin, event.getPlayer(), "&d✓ &7Rune of Protection apsaugojo ir sutaisė daiktą. Runa sunaudota.");
    }

    @EventHandler
    public void craft(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (!kind(item).isEmpty()) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }
}