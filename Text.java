package lt.eldoria.fronts;

import com.cryptomorin.xseries.XMaterial;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class Text {
    private Text() {}

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    public static void send(EldoriaFronts plugin, CommandSender sender, String text) {
        sender.sendMessage(color(plugin.getConfig().getString("prefix", "&5✦ &dFortai &8» &7") + text));
    }

    public static String money(double amount) {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        symbols.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.##", symbols).format(amount);
    }

    public static String time(long seconds) {
        seconds = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    public static ItemStack material(String name) {
        ItemStack item = XMaterial.matchXMaterial(name).map(XMaterial::parseItem).orElse(null);
        if (item == null) throw new IllegalArgumentException("Nepalaikoma medžiaga: " + name);
        return item;
    }

    public static ItemStack icon(String material, String name, String... lines) {
        return icon(material, name, Arrays.asList(lines));
    }

    public static ItemStack icon(String material, String name, List<String> lines) {
        ItemStack item = material(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        meta.setLore(lines.stream().map(Text::color).toList());
        item.setItemMeta(meta);
        return item;
    }

    public static boolean room(Player player, List<ItemStack> items) {
        List<ItemStack> contents = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) contents.add(stack == null ? null : stack.clone());
        for (ItemStack input : items) {
            int left = input.getAmount();
            for (ItemStack stack : contents) {
                if (stack != null && stack.isSimilar(input)) {
                    int move = Math.min(left, Math.max(0, stack.getMaxStackSize() - stack.getAmount()));
                    stack.setAmount(stack.getAmount() + move);
                    left -= move;
                }
            }
            for (int i = 0; i < contents.size() && left > 0; i++) {
                if (contents.get(i) == null || contents.get(i).getType().isAir()) {
                    ItemStack stack = input.clone();
                    int move = Math.min(left, stack.getMaxStackSize());
                    stack.setAmount(move);
                    contents.set(i, stack);
                    left -= move;
                }
            }
            if (left > 0) return false;
        }
        return true;
    }

    public static int count(Player player, ItemStack template, boolean anyMeta) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && (anyMeta ? item.getType() == template.getType() : item.isSimilar(template))) count += item.getAmount();
        }
        return count;
    }

    public static int coins(Player player) {
        return count(player, material("EMERALD"), true) + 9 * count(player, material("EMERALD_BLOCK"), true);
    }

    public static boolean payCoins(Player player, double amount, List<ItemStack> rewards) {
        if (!Double.isFinite(amount) || amount < 1 || amount != Math.rint(amount) || amount > coins(player)) return false;
        ItemStack[] contents = copyContents(player);
        int left = (int) amount;
        for (String material : List.of("EMERALD", "EMERALD_BLOCK")) {
            int value = material.equals("EMERALD") ? 1 : 9;
            for (int i = 0; i < contents.length && left > 0; i++) {
                ItemStack item = contents[i];
                if (item == null || item.getType() != material(material).getType()) continue;
                int take = Math.min(item.getAmount(), (left + value - 1) / value);
                left -= take * value;
                if (take == item.getAmount()) contents[i] = null;
                else item.setAmount(item.getAmount() - take);
            }
        }
        List<ItemStack> outputs = new ArrayList<>(rewards);
        if (left < 0) outputs.addAll(coinStacks(-left));
        return storeExchange(player, contents, outputs);
    }

    public static boolean giveCoins(Player player, double amount) {
        return sellForCoins(player, null, 0, amount);
    }

    public static boolean sellForCoins(Player player, ItemStack payment, int quantity, double amount) {
        if (!Double.isFinite(amount) || amount < 1 || amount != Math.rint(amount)
                || amount > (long) player.getInventory().getStorageContents().length * 64 * 9) return false;
        return exchange(player, payment, quantity, false, coinStacks((int) amount));
    }

    private static List<ItemStack> coinStacks(int amount) {
        List<ItemStack> rewards = new ArrayList<>();
        int blocks = amount > 64 ? amount / 9 : 0;
        int left = blocks == 0 ? amount : amount % 9;
        while (blocks > 0) {
            ItemStack stack = material("EMERALD_BLOCK");
            stack.setAmount(Math.min(blocks, 64));
            rewards.add(stack);
            blocks -= stack.getAmount();
        }
        while (left > 0) {
            ItemStack stack = material("EMERALD");
            stack.setAmount(Math.min(left, 64));
            rewards.add(stack);
            left -= stack.getAmount();
        }
        return rewards;
    }

    public static boolean deliverForCoins(Player player, List<ItemStack> payments, long reward) {
        if (reward < 1 || reward > 20736) return false;
        ItemStack[] contents = copyContents(player);
        for (ItemStack payment : payments) {
            int left = payment.getAmount();
            for (int i = 0; i < contents.length && left > 0; i++) {
                ItemStack item = contents[i];
                if (item == null || item.getType() != payment.getType()) continue;
                int take = Math.min(left, item.getAmount());
                left -= take;
                if (take == item.getAmount()) contents[i] = null;
                else item.setAmount(item.getAmount() - take);
            }
            if (left > 0) return false;
        }
        return storeExchange(player, contents, coinStacks((int) reward));
    }

    private static ItemStack[] copyContents(Player player) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) if (contents[i] != null) contents[i] = contents[i].clone();
        return contents;
    }

    private static boolean exchange(Player player, ItemStack payment, int quantity, boolean anyMeta, List<ItemStack> rewards) {
        ItemStack[] contents = copyContents(player);
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null) continue;
            if (quantity <= 0 || payment == null || !(anyMeta ? item.getType() == payment.getType() : item.isSimilar(payment))) continue;
            int take = Math.min(quantity, item.getAmount());
            quantity -= take;
            if (take == item.getAmount()) contents[i] = null;
            else contents[i].setAmount(item.getAmount() - take);
        }
        if (quantity > 0) return false;
        return storeExchange(player, contents, rewards);
    }

    private static boolean storeExchange(Player player, ItemStack[] contents, List<ItemStack> rewards) {
        for (ItemStack input : rewards) {
            int left = input.getAmount();
            for (ItemStack stack : contents) {
                if (stack == null || !stack.isSimilar(input)) continue;
                int move = Math.min(left, Math.max(0, stack.getMaxStackSize() - stack.getAmount()));
                stack.setAmount(stack.getAmount() + move);
                left -= move;
            }
            for (int i = 0; i < contents.length && left > 0; i++) {
                if (contents[i] != null && !contents[i].getType().isAir()) continue;
                ItemStack stack = input.clone();
                stack.setAmount(Math.min(left, stack.getMaxStackSize()));
                contents[i] = stack;
                left -= stack.getAmount();
            }
            if (left > 0) return false;
        }
        player.getInventory().setStorageContents(contents);
        return true;
    }

    public static void remove(Player player, ItemStack template, int amount, boolean anyMeta) {
        ItemStack[] items = player.getInventory().getStorageContents();
        for (int i = 0; i < items.length && amount > 0; i++) {
            ItemStack item = items[i];
            if (item == null || !(anyMeta ? item.getType() == template.getType() : item.isSimilar(template))) continue;
            int take = Math.min(amount, item.getAmount());
            amount -= take;
            if (take == item.getAmount()) items[i] = null;
            else item.setAmount(item.getAmount() - take);
        }
        player.getInventory().setStorageContents(items);
    }
}