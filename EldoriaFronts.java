package lt.eldoria.fronts;

import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

@Getter
public final class EldoriaFronts extends JavaPlugin {
    private RaceBridge races;
    private StateStore store;
    private FrontManager fronts;
    private Items items;
    private Menus menus;
    private AdminMenus adminMenus;
    private NativeTrades trades;
    private PlayerContracts contracts;
    private FortAccess fortAccess;
    private ProfessionFortBridge professionFortBridge;
    private NamespacedKey npcKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Catalog.initialize(this);
        npcKey = new NamespacedKey(this, "front_npc");
        try {
            races = new RaceBridge(this);
        } catch (ReflectiveOperationException | IllegalStateException exception) {
            getLogger().severe("Nepavyko prijungti rasių papildinio: " + exception.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        store = new StateStore(this);
        items = new Items(this);
        fronts = new FrontManager(this);
        menus = new Menus(this);
        adminMenus = new AdminMenus(this);
        trades = new NativeTrades(this);
        contracts = new PlayerContracts(this);
        fortAccess = new FortAccess(this);
        FrontCommand command = new FrontCommand(this);
        getCommand("fortai").setExecutor(command);
        getCommand("fortai").setTabCompleter(command);
        Bukkit.getPluginManager().registerEvents(menus, this);
        Bukkit.getPluginManager().registerEvents(adminMenus, this);
        Bukkit.getPluginManager().registerEvents(items, this);
        Bukkit.getPluginManager().registerEvents(new FrontListener(this), this);
        Bukkit.getPluginManager().registerEvents(trades, this);
        Bukkit.getPluginManager().registerEvents(contracts, this);
        Bukkit.getPluginManager().registerEvents(fortAccess, this);
        professionFortBridge = new ProfessionFortBridge(this);
        Bukkit.getPluginManager().registerEvents(professionFortBridge, this);
        professionFortBridge.connect();
        fronts.start();
    }

    @Override
    public void onDisable() {
        if (professionFortBridge != null) professionFortBridge.close();
        if (trades != null) trades.closeAll();
        if (adminMenus != null) adminMenus.closeAll();
        if (menus != null) menus.closeAll();
        if (fronts != null) fronts.close();
    }

    public boolean awardQuestCoins(Player player, double baseAmount) {
        if (!Bukkit.isPrimaryThread() || fronts == null) return false;
        return fronts.awardQuest(player, baseAmount);
    }
}