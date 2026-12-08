package lt.eldoria.fronts;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RaceBridge {
    private final Object manager;
    private final Method getRace;
    private final Method getConfiguredRaces;
    private final EldoriaFronts plugin;
    private boolean warned;
    private Plugin professions;
    private Method getProfessionManager;
    private Method hasProfession;
    private final Map<String, Object> professionTypes = new LinkedHashMap<>();
    private boolean professionWarned;

    public RaceBridge(EldoriaFronts plugin) throws ReflectiveOperationException {
        this.plugin = plugin;
        Plugin races = Bukkit.getPluginManager().getPlugin("RaceBorderProgression");
        if (races == null || !races.isEnabled()) throw new IllegalStateException("RaceBorderProgression neveikia");
        manager = races.getClass().getMethod("getRaceManager").invoke(races);
        getRace = manager.getClass().getMethod("getRace", UUID.class);
        getConfiguredRaces = manager.getClass().getMethod("getConfiguredRaces");
        connectProfessions();
    }

    public boolean merchant(Player player) {
        return profession(player, "MERCHANT", null);
    }

    public boolean wizard(Player player) {
        return profession(player, "ENCHANTER", "wizard");
    }

    public boolean alchemist(Player player) {
        return profession(player, "ALCHEMIST", "alchemist");
    }

    private boolean connectProfessions() {
        Plugin candidate = Bukkit.getPluginManager().getPlugin("Professions");
        if (candidate == null || !candidate.isEnabled()) {
            warnProfession("Professions papildinys neįdiegtas arba išjungtas");
            return false;
        }
        if (candidate == professions && hasProfession != null) return true;
        try {
            Class<?> type = Class.forName("com.server.professions.profession.ProfessionType", true, candidate.getClass().getClassLoader());
            Method accessor = candidate.getClass().getMethod("getProfessionManager");
            Method check = accessor.getReturnType().getMethod("hasProfession", UUID.class, type);
            professionTypes.clear();
            for (Object value : type.getEnumConstants())
                professionTypes.put(((Enum<?>) value).name(), value);
            professions = candidate;
            getProfessionManager = accessor;
            hasProfession = check;
            professionWarned = false;
            plugin.getLogger().info("Prijungtas Professions API: atpažįstamos visos pasirinktos profesijos.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnProfession(exception.toString());
            return false;
        }
    }

    private boolean profession(Player player, String type, String fallbackPermission) {
        if (!connectProfessions())
            return fallbackPermission != null && player.hasPermission("eldoriafronts.profession." + fallbackPermission);
        try {
            Object professionManager = getProfessionManager.invoke(professions);
            return professionManager != null && Boolean.TRUE.equals(hasProfession.invoke(professionManager, player.getUniqueId(), professionTypes.get(type)));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnProfession(exception.toString());
            return false;
        }
    }

    private void warnProfession(String reason) {
        if (!professionWarned) {
            professionWarned = true;
            plugin.getLogger().warning("Nepavyko prijungti Professions API: " + reason + ". Fortų NPC Prekeivio patikra netaikoma.");
        }
    }

    public List<String> selectedProfessions(Player player) {
        if (!connectProfessions()) return List.of();
        List<String> result = new ArrayList<>();
        for (String type : professionTypes.keySet())
            if (profession(player, type, null)) result.add(type);
        return result;
    }

    public boolean hasProfession(Player player, String type) {
        return profession(player, type, null);
    }

    public static String professionName(String type) {
        return switch (type) {
            case "FARMER" -> "Ūkininkas";
            case "BLACKSMITH" -> "Kalvis";
            case "ENCHANTER" -> "Būrėjas / Žynys";
            case "BAKER" -> "Kepėjas";
            case "MERCHANT" -> "Pirklys";
            case "ALCHEMIST" -> "Eliksyrininkas";
            case "SHEPHERD" -> "Piemuo";
            default -> type;
        };
    }

    public enum XpResult { GRANTED, MAX_LEVEL, FAILED }

    public XpResult awardProfessionXp(Player player, String type, long amount) {
        if (amount <= 0 || !hasProfession(player, type)) return XpResult.FAILED;
        try {
            Object professionType = professionTypes.get(type);
            Class<?> typeClass = professionType.getClass();
            Object professionManager = getProfessionManager.invoke(professions);
            Object profile = professionManager.getClass().getMethod("getProfile", UUID.class)
                    .invoke(professionManager, player.getUniqueId());
            if (profile == null) return XpResult.FAILED;
            Object data = profile.getClass().getMethod("data", typeClass).invoke(profile, professionType);
            int level = ((Number) data.getClass().getMethod("getLevel").invoke(data)).intValue();
            if (level >= professions.getConfig().getInt("levels.max-level", 100)) return XpResult.MAX_LEVEL;
            Class<?> sourceClass = Class.forName("com.server.professions.xp.XPSource", true, professions.getClass().getClassLoader());
            Object source = sourceClass.getField("QUEST_REWARD").get(null);
            Object xpManager = professions.getClass().getMethod("getXPManager").invoke(professions);
            Method award = xpManager.getClass().getMethod("addXP", Player.class, typeClass, long.class, sourceClass);
            if (!Boolean.TRUE.equals(award.invoke(xpManager, player, professionType, amount, source))) return XpResult.FAILED;
            return XpResult.GRANTED;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnProfession(exception.toString());
            return XpResult.FAILED;
        }
    }

    public void saveProfessions(Player player) {
        if (!connectProfessions()) return;
        try {
            Object professionManager = getProfessionManager.invoke(professions);
            professionManager.getClass().getMethod("savePlayer", UUID.class).invoke(professionManager, player.getUniqueId());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnProfession(exception.toString());
        }
    }

    public String race(Player player) {
        try {
            Object race = getRace.invoke(manager, player.getUniqueId());
            return race == null ? null : (String) race.getClass().getMethod("getId").invoke(race);
        } catch (ReflectiveOperationException exception) {
            warn(exception);
            return null;
        }
    }

    public Map<String, String> races() {
        Map<String, String> result = new LinkedHashMap<>();
        try {
            for (Object race : (Collection<?>) getConfiguredRaces.invoke(manager)) {
                String id = (String) race.getClass().getMethod("getId").invoke(race);
                String name = (String) race.getClass().getMethod("getDisplayName").invoke(race);
                result.put(id, name);
            }
        } catch (ReflectiveOperationException exception) {
            warn(exception);
        }
        return result;
    }

    public String name(String id) {
        return id == null ? "Neutralus" : races().getOrDefault(id, id);
    }

    private void warn(Exception exception) {
        if (!warned) {
            warned = true;
            plugin.getLogger().severe("Rasių API klaida: " + exception.getMessage());
        }
    }
}