package lt.eldoria.fronts;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StateStore {
    private final EldoriaFronts plugin;
    private final File file;

    public StateStore(EldoriaFronts plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "data.yml");
    }

    public Map<FrontType, Front> loadFronts() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        if (file.isFile() && data.getInt("capture-region-version") < 1) {
            try {
                java.nio.file.Files.copy(file.toPath(), new File(plugin.getDataFolder(),
                        "data-before-capture-regions-" + System.currentTimeMillis() + ".yml").toPath());
            } catch (IOException exception) {
                throw new IllegalStateException("Nepavyko sukurti fortų ribų atsarginės kopijos", exception);
            }
        }
        if (file.isFile() && data.getInt("forts-layout-version") < 1) {
            try {
                java.nio.file.Files.copy(file.toPath(), new File(plugin.getDataFolder(),
                        "data-before-forts-" + System.currentTimeMillis() + ".yml").toPath());
            } catch (IOException exception) {
                throw new IllegalStateException("Nepavyko sukurti senų teritorijų kopijos", exception);
            }
            for (String removed : List.of("alchemijos", "kasyklu")) {
                ConfigurationSection old = data.getConfigurationSection("fronts." + removed);
                if (old == null) continue;
                org.bukkit.Location npc = old.getLocation("npc");
                if (npc != null && npc.getWorld() != null) {
                    npc.getChunk().load();
                    for (org.bukkit.entity.Entity entity : npc.getChunk().getEntities()) {
                        String id = entity.getPersistentDataContainer().get(plugin.getNpcKey(), org.bukkit.persistence.PersistentDataType.STRING);
                        if (removed.equals(id)) entity.remove();
                    }
                }
                org.bukkit.Location flag = old.getLocation("flag");
                if (flag != null && flag.getWorld() != null && flag.getBlock().getType().name().contains("BANNER"))
                    flag.getBlock().setType(Text.material("AIR").getType());
            }
        }
        Map<FrontType, Front> result = new EnumMap<>(FrontType.class);
        for (FrontType type : FrontType.values()) {
            Front front = new Front(type);
            ConfigurationSection section = data.getConfigurationSection("fronts." + type.getId());
            if (section == null && data.getInt("forts-layout-version") < 1) {
                String legacy = switch (type) { case MAGIJOS -> "enchantu"; case UOSTO -> "prekybos"; default -> type.getId(); };
                section = data.getConfigurationSection("fronts." + legacy);
            }
            if (section != null) {
                front.setPos1(section.getLocation("pos1"));
                front.setPos2(section.getLocation("pos2"));
                front.setCapturePos1(section.getLocation("capture-pos1"));
                front.setCapturePos2(section.getLocation("capture-pos2"));
                front.setNpcLocation(section.getLocation("npc"));
                front.setOwner(section.getString("owner"));
                front.setExpiresAt(section.getLong("expires"));
                front.setCompletedContractWindow(section.getLong("contract-window", -1));
                front.setEnabled(section.getBoolean("enabled", true));
                front.setCapturing(section.getString("capturing"));
                front.setProgress(Math.max(0, section.getInt("progress")));
                front.setCapturePaused(section.getBoolean("capture-paused"));
                front.setBrewingUnlocked(section.getBoolean("brewing-unlocked"));
                front.setEnchantingUnlocked(section.getBoolean("enchanting-unlocked"));
                String uuid = section.getString("npc-id");
                if (uuid != null) {
                    try { front.setNpcId(UUID.fromString(uuid)); }
                    catch (IllegalArgumentException ignored) { }
                }
                if (front.getExpiresAt() <= System.currentTimeMillis()) front.setOwner(null);
                if (type == FrontType.MAGIJOS && front.getOwner() != null && data.getInt("magic-bonus-version") < 1) {
                    front.setBrewingUnlocked(true);
                    front.setEnchantingUnlocked(true);
                }
                org.bukkit.Location flag = section.getLocation("flag");
                if (data.getInt("capture-region-version") < 1) {
                    front.stopCapture();
                    if (front.getCapturePos1() == null && front.getCapturePos2() == null && front.contains(flag)) {
                        org.bukkit.Location first = front.getPos1();
                        org.bukkit.Location second = front.getPos2();
                        front.setCapturePos1(new org.bukkit.Location(flag.getWorld(),
                                Math.max(Math.min(first.getBlockX(), second.getBlockX()), flag.getBlockX() - 5),
                                Math.max(Math.min(first.getBlockY(), second.getBlockY()), flag.getBlockY() - 5),
                                Math.max(Math.min(first.getBlockZ(), second.getBlockZ()), flag.getBlockZ() - 5)));
                        front.setCapturePos2(new org.bukkit.Location(flag.getWorld(),
                                Math.min(Math.max(first.getBlockX(), second.getBlockX()), flag.getBlockX() + 5),
                                Math.min(Math.max(first.getBlockY(), second.getBlockY()), flag.getBlockY() + 5),
                                Math.min(Math.max(first.getBlockZ(), second.getBlockZ()), flag.getBlockZ() + 5)));
                        plugin.getLogger().info(type.getDisplay() + ": aplink seną vėliavą sukurta užėmimo zona. Ribas keisk per /fortas admin.");
                    }
                }
                if (flag != null && flag.getWorld() != null) {
                    flag.getChunk().load();
                    if (flag.getBlock().getType().name().contains("BANNER")) flag.getBlock().setType(Text.material("AIR").getType());
                }
            }
            result.put(type, front);
        }
        return result;
    }

    public Map<String, RaceAccount> loadAccounts() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        if (file.isFile() && data.getInt("economy-version") < 2) {
            try {
                java.nio.file.Files.copy(file.toPath(), new File(plugin.getDataFolder(),
                        "data-before-emeralds-" + System.currentTimeMillis() + ".yml").toPath());
            } catch (IOException exception) {
                throw new IllegalStateException("Nepavyko sukurti senų fondų atsarginės kopijos", exception);
            }
        }
        Map<String, RaceAccount> result = new LinkedHashMap<>();
        ConfigurationSection section = data.getConfigurationSection("accounts");
        if (section == null) return result;
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) continue;
            String id = entry.getString("race");
            if (id == null) continue;
            RaceAccount account = new RaceAccount();
            double balance = Math.max(0, entry.getDouble("balance"));
            account.setBalance(data.getInt("economy-version") < 2 ? Math.floor(balance / 100) : balance);
            account.setLastSupply(entry.getLong("last-supply"));
            account.setContractBoost(entry.getBoolean("contract-boost"));
            List<?> stacks = entry.getList("arsenal");
            if (stacks != null) for (Object item : stacks) if (item instanceof ItemStack stack) account.getArsenal().add(stack);
            result.put(id, account);
        }
        return result;
    }

    public void save(Map<FrontType, Front> fronts, Map<String, RaceAccount> accounts) {
        YamlConfiguration data = new YamlConfiguration();
        data.set("economy-version", 2);
        data.set("forts-layout-version", 1);
        data.set("magic-bonus-version", 1);
        data.set("capture-region-version", 1);
        for (Front front : fronts.values()) {
            String path = "fronts." + front.getType().getId() + ".";
            data.set(path + "pos1", front.getPos1());
            data.set(path + "pos2", front.getPos2());
            data.set(path + "capture-pos1", front.getCapturePos1());
            data.set(path + "capture-pos2", front.getCapturePos2());
            data.set(path + "npc", front.getNpcLocation());
            data.set(path + "npc-id", front.getNpcId() == null ? null : front.getNpcId().toString());
            data.set(path + "owner", front.getOwner());
            data.set(path + "expires", front.getExpiresAt());
            data.set(path + "contract-window", front.getCompletedContractWindow());
            data.set(path + "enabled", front.isEnabled());
            data.set(path + "capturing", front.getCapturing());
            data.set(path + "progress", front.getProgress());
            data.set(path + "capture-paused", front.isCapturePaused());
            data.set(path + "brewing-unlocked", front.isBrewingUnlocked());
            data.set(path + "enchanting-unlocked", front.isEnchantingUnlocked());
        }
        int index = 0;
        for (Map.Entry<String, RaceAccount> entry : accounts.entrySet()) {
            String path = "accounts." + index++ + ".";
            RaceAccount account = entry.getValue();
            data.set(path + "race", entry.getKey());
            data.set(path + "balance", account.getBalance());
            data.set(path + "last-supply", account.getLastSupply());
            data.set(path + "contract-boost", account.isContractBoost());
            data.set(path + "arsenal", account.getArsenal());
        }
        try { data.save(file); }
        catch (IOException exception) { plugin.getLogger().severe("Nepavyko išsaugoti fortų: " + exception.getMessage()); }
    }
}