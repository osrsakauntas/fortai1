package lt.eldoria.fronts;

import com.cryptomorin.xseries.XSound;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class FrontManager {
    private final EldoriaFronts plugin;
    private final Map<FrontType, Front> fronts;
    private final Map<String, RaceAccount> accounts;
    private final Map<FrontType, BossBar> bars = new EnumMap<>(FrontType.class);
    private BukkitTask task;
    private int ticks;
    private long announcedWindow = -1;

    public FrontManager(EldoriaFronts plugin) {
        this.plugin = plugin;
        fronts = plugin.getStore().loadFronts();
        accounts = plugin.getStore().loadAccounts();
    }

    public Collection<Front> all() { return fronts.values(); }
    public Front get(FrontType type) { return fronts.get(type); }
    public RaceAccount account(String race) { return accounts.computeIfAbsent(race, key -> new RaceAccount()); }
    public void save() {
        plugin.getStore().save(fronts, accounts);
        if (plugin.getContracts() != null) plugin.getContracts().save();
    }

    public Collection<String> accountRaces() { return new ArrayList<>(accounts.keySet()); }

    private Front activeCapture() {
        return all().stream().filter(front -> front.getCapturing() != null).findFirst().orElse(null);
    }

    public boolean adminStart(Front front, String race) {
        if (!front.ready() || !plugin.getRaces().races().containsKey(race)) return false;
        Front active = activeCapture();
        if (active != null && active != front) return false;
        front.stopCapture();
        front.setCapturing(race);
        broadcast("&d» &7Administratorius pradėjo &f" + front.getType().getDisplay() + " &7užėmimą rasei &f" + plugin.getRaces().name(race) + "&7.");
        notifyDefenders(front);
        adminSave();
        return true;
    }

    public void adminCancel(Front front) {
        front.stopCapture();
        adminSave();
    }

    public void adminPause(Front front, boolean paused) {
        if (front.getCapturing() == null) return;
        front.setCapturePaused(paused);
        front.setAbsentSeconds(0);
        adminSave();
    }

    public boolean adminFinish(Front front) {
        if (!front.ready() || front.getCapturing() == null) return false;
        capture(front);
        adminSave();
        return true;
    }

    public boolean adminOwner(Front front, String race) {
        if (race == null) {
            neutralize(front, false);
            broadcast("&7Administratorius padarė &f" + front.getType().getDisplay() + " &7neutralų.");
            adminSave();
            return true;
        }
        if (!front.ready() || !plugin.getRaces().races().containsKey(race)) return false;
        front.stopCapture();
        front.setCapturing(race);
        capture(front);
        adminSave();
        return true;
    }

    public void adminRemoveNpc(Front front) {
        removeNpc(front);
        front.setNpcLocation(null);
        neutralize(front, false);
        adminSave();
    }

    public boolean adminRestoreNpc(Front front) {
        if (front.getNpcLocation() == null || front.getNpcLocation().getWorld() == null) return false;
        front.getNpcLocation().getChunk().load();
        removeNpc(front);
        ensureNpc(front);
        adminSave();
        return true;
    }

    public void adminClearCaptureRegion(Front front) {
        front.setCapturePos1(null);
        front.setCapturePos2(null);
        neutralize(front, false);
        adminSave();
    }

    public boolean adminContract(Front front, boolean reward) {
        if (reward) {
            if (!front.ready() || front.getOwner() == null || front.getExpiresAt() <= System.currentTimeMillis()
                    || front.getCompletedContractWindow() == contractWindow()) return false;
            RaceAccount account = account(front.getOwner());
            account.setBalance(account.getBalance() + Math.round(front.getType().getContractReward() * (account.isContractBoost() ? 1.25 : 1)));
            account.setContractBoost(false);
            front.setCompletedContractWindow(contractWindow());
        } else front.setCompletedContractWindow(-1);
        adminSave();
        return true;
    }

    public void adminSave() {
        plugin.getMenus().closeInvalid();
        plugin.getFortAccess().closeInvalid();
        save();
    }

    public void start() {
        Front active = null;
        for (Front front : all()) {
            if (front.getCapturing() != null) {
                if (active == null) active = front;
                else {
                    front.stopCapture();
                    plugin.getLogger().warning("Nutrauktas papildomas " + front.getType().getDisplay()
                            + " užėmimas: vienu metu galima užiminėti tik vieną fortą.");
                }
            }
            bars.put(front.getType(), Bukkit.createBossBar(front.getType().getDisplay(), BarColor.PURPLE, BarStyle.SOLID));
            if (front.getNpcLocation() != null && front.getNpcLocation().getWorld() != null) {
                front.getNpcLocation().getChunk().load();
                ensureNpc(front);
            }
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        save();
    }

    public void close() {
        if (task != null) task.cancel();
        bars.values().forEach(BossBar::removeAll);
        for (Front front : all()) removeNpc(front);
        save();
    }

    public Front at(Location location) {
        return all().stream().filter(front -> front.contains(location)).findFirst().orElse(null);
    }

    public boolean owns(Player player, Front front) {
        String race = plugin.getRaces().race(player);
        return controls(race, front);
    }

    public boolean controls(String race, Front front) {
        return front != null && front.ready() && race != null && race.equals(front.getOwner())
                && front.getExpiresAt() > System.currentTimeMillis();
    }

    public boolean access(Player player, Front front) {
        return owns(player, front) && front.contains(player.getLocation())
                && front.getNpcLocation().getWorld().equals(player.getWorld())
                && front.getNpcLocation().distanceSquared(player.getLocation()) <= 64;
    }

    public int owned(String race) {
        if (race == null) return 0;
        return (int) all().stream().filter(front -> race.equals(front.getOwner())
                && front.ready() && front.getExpiresAt() > System.currentTimeMillis()).count();
    }

    public boolean arsenalUnlocked(String race) {
        return race != null && owned(race) == FrontType.values().length;
    }

    public boolean canUseArsenal(Player player) {
        return arsenalUnlocked(plugin.getRaces().race(player));
    }

    public void arsenalDenied(Player player) {
        Text.send(plugin, player, "&d! &7Rasės arsenalui ir arsenalo dėžei reikia vienu metu valdyti &fvisus 3 fortus&7.");
    }

    public double bonus(String race) {
        int count = owned(race);
        double bonus = count >= 3 ? plugin.getConfig().getDouble("quest-bonus-three-fronts", 0.10)
                : count >= 2 ? plugin.getConfig().getDouble("quest-bonus-two-fronts", 0.05) : 0;
        return Double.isFinite(bonus) ? Math.max(0, Math.min(1, bonus)) : 0;
    }

    public List<String> benefits(Front front) {
        return switch (front.getType()) {
            case KALVYSTES -> List.of("&dForto prieiga", "&7Valdančios rasės nariai gali naudotis anviliu.", "");
            case UOSTO -> List.of("&dForto prieiga", "&7Valdančios rasės nariai gali žvejoti.", "");
            case MAGIJOS -> List.of("&dPapildomos profesijų galimybės", "&7Be forto: Eliksyrininkas gamina potionus.", "&7Be forto: Būrėjas naudoja užbūrimo stalą.",
                    "&7Valdant fortą abi profesijos gali naudoti abu.",
                    "&7Būrėjo potionų bonusas: &f" + (front.isBrewingUnlocked() && controls(front.getOwner(), front) ? "Aktyvus" : "Neaktyvus"),
                    "&7Eliksyrininko užbūrimų bonusas: &f" + (front.isEnchantingUnlocked() && controls(front.getOwner(), front) ? "Aktyvus" : "Neaktyvus"), "");
        };
    }

    public boolean setCorner(Player player, Front front, boolean first) {
        Location old = first ? front.getPos1() : front.getPos2();
        Location position = player.getLocation().getBlock().getLocation();
        if (first) front.setPos1(position); else front.setPos2(position);
        boolean valid = (front.getPos1() == null || front.getPos2() == null || front.hasRegion())
                && all().stream().noneMatch(other -> other != front && front.overlaps(other))
                && (!front.hasRegion() || ((front.getNpcLocation() == null || front.contains(front.getNpcLocation()))
                && (front.getCapturePos1() == null || front.contains(front.getCapturePos1()))
                && (front.getCapturePos2() == null || front.contains(front.getCapturePos2()))));
        if (!valid) {
            if (first) front.setPos1(old); else front.setPos2(old);
            Text.send(plugin, player, "&d! &7Forto kampai turi būti tame pačiame pasaulyje, nepersidengti su kitu fortu ir apimti NPC bei visą užėmimo zoną.");
            return false;
        }
        neutralize(front, false);
        save();
        Text.send(plugin, player, "&d✓ &7Išsaugota &f" + (first ? "pos1" : "pos2") + " &7fortui &f" + front.getType().getDisplay() + ". Pažymėk visą teritorijos aukštį.");
        return true;
    }

    public boolean setCaptureCorner(Player player, Front front, boolean first) {
        Location position = player.getLocation().getBlock().getLocation();
        if (!front.contains(position)) {
            Text.send(plugin, player, "&d! &7Pirmiausia pažymėk forto teritoriją ir atsistok jos viduje. Visa užėmimo zona turi tilpti forte.");
            return false;
        }
        if (first) front.setCapturePos1(position); else front.setCapturePos2(position);
        neutralize(front, false);
        adminSave();
        Text.send(plugin, player, "&d✓ &7Išsaugota užėmimo zonos &f" + (first ? "pos1" : "pos2")
                + " &7fortui &f" + front.getType().getDisplay() + "&7. Pažymėk ir žaidėjų stovėjimo aukštį.");
        return true;
    }

    public void placeNpc(Player player, Front front) {
        if (!front.contains(player.getLocation())) {
            Text.send(plugin, player, "&d! &7Pirmiausia nustatyk pos1 / pos2 ir atsistok teritorijos viduje.");
            return;
        }
        removeNpc(front);
        front.setNpcLocation(player.getLocation().clone());
        ensureNpc(front);
        save();
        Text.send(plugin, player, "&d✓ &7Sukurtas NPC: &f" + front.getType().getNpc());
    }

    public void reset(Front front) {
        removeNpc(front);
        neutralize(front, false);
        front.setNpcLocation(null);
        front.setPos1(null);
        front.setPos2(null);
        front.setCapturePos1(null);
        front.setCapturePos2(null);
        save();
    }

    public Front npc(Entity entity) {
        String id = entity.getPersistentDataContainer().get(plugin.getNpcKey(), PersistentDataType.STRING);
        if ("enchantu".equals(id)) id = "magijos";
        if ("prekybos".equals(id)) id = "uosto";
        FrontType type = id == null ? null : FrontType.find(id);
        return type == null ? null : get(type);
    }

    public void ensureNpc(Front front) {
        Location location = front.getNpcLocation();
        if (location == null || location.getWorld() == null || !location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return;
        Entity known = front.getNpcId() == null ? null : Bukkit.getEntity(front.getNpcId());
        if (known instanceof Villager && known.isValid() && npc(known) == front
                && front.getType().getId().equals(known.getPersistentDataContainer().get(plugin.getNpcKey(), PersistentDataType.STRING))) return;
        for (Entity entity : location.getChunk().getEntities()) if (npc(entity) == front) entity.remove();
        Villager villager = location.getWorld().spawn(location, Villager.class);
        villager.getPersistentDataContainer().set(plugin.getNpcKey(), PersistentDataType.STRING, front.getType().getId());
        villager.setCustomName(Text.color("&d" + front.getType().getNpc()));
        villager.setCustomNameVisible(true);
        villager.setProfession(Villager.Profession.valueOf(front.getType().getProfession()));
        villager.setAI(false);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setCollidable(false);
        villager.setGravity(false);
        villager.setPersistent(true);
        villager.setRemoveWhenFarAway(false);
        villager.setAdult();
        villager.setAgeLock(true);
        villager.setRecipes(List.of());
        front.setNpcId(villager.getUniqueId());
    }

    private void removeNpc(Front front) {
        if (front.getNpcId() != null) {
            Entity entity = Bukkit.getEntity(front.getNpcId());
            if (entity != null && npc(entity) == front) entity.remove();
        }
        Location location = front.getNpcLocation();
        if (location != null && location.getWorld() != null && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            for (Entity entity : location.getChunk().getEntities()) if (npc(entity) == front) entity.remove();
        }
        front.setNpcId(null);
    }

    public void startCapture(Player player, Front front) {
        String race = plugin.getRaces().race(player);
        if (race == null) { Text.send(plugin, player, "&d! &7Pirmiausia prisijunk prie rasės."); return; }
        if (!front.ready() || !front.captureContains(player.getLocation()) || !fighter(player)) {
            Text.send(plugin, player, "&d! &7Atsistok įrengto forto užėmimo zonoje, kad galėtum pradėti užėmimą.");
            return;
        }
        if (owns(player, front)) { Text.send(plugin, player, "&7Fortas jau priklauso tavo rasei."); return; }
        if (front.getCapturing() != null) {
            Text.send(plugin, player, "&d! &7Fortą jau užiminėja &f" + plugin.getRaces().name(front.getCapturing()) + "&7. Norėdami perimti užėmimą, pašalinkite visus šios rasės žaidėjus iš užėmimo zonos ir likite joje vienintelė rasė.");
            return;
        }
        Front active = activeCapture();
        if (active != null) {
            Text.send(plugin, player, "&d! &7Šiuo metu &f" + plugin.getRaces().name(active.getCapturing())
                    + " &7užiminėja &f" + active.getType().getDisplay()
                    + "&7. Vienu metu serveryje galima užiminėti tik vieną fortą. Palauk, kol užėmimas baigsis arba bus nutrauktas.");
            return;
        }
        front.setCapturing(race);
        front.setProgress(0);
        front.setAbsentSeconds(0);
        front.setCapturePaused(false);
        broadcast("&f" + plugin.getRaces().name(race) + " &7pradėjo užimti &f" + front.getType().getDisplay() + "&7! Užėmimo laikas: &f" + Text.time(captureSeconds()));
        notifyDefenders(front);
        save();
    }

    private void notifyDefenders(Front front) {
        List<Player> nearby = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (front.contains(player.getLocation())) nearby.add(player);
            if (!Objects.equals(front.getOwner(), front.getCapturing())
                    && controls(plugin.getRaces().race(player), front)) {
                Text.send(plugin, player, "&5⚔ &dJūsų rasės fortas puolamas! &f"
                        + plugin.getRaces().name(front.getCapturing()) + " &7bando perimti &f"
                        + front.getType().getDisplay() + "&7. Skubėkite ginti forto!");
                XSound.matchXSound("BLOCK_NOTE_BLOCK_PLING").ifPresent(sound -> sound.play(player));
            }
        }
        updateBar(front, nearby, false);
    }

    private boolean fighter(Player player) {
        return player.isOnline() && !player.isDead() && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }

    public int captureSeconds() { return Math.max(1, plugin.getConfig().getInt("capture-seconds", 300)); }
    public int contractSeconds() { return Math.max(60, plugin.getConfig().getInt("contract-seconds", 1800)); }
    public long contractWindow() { return System.currentTimeMillis() / (contractSeconds() * 1000L); }
    public long nextContractSeconds() { return contractSeconds() - System.currentTimeMillis() / 1000 % contractSeconds(); }

    private void tick() {
        ticks++;
        long now = System.currentTimeMillis();
        Map<UUID, String> races = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) races.put(player.getUniqueId(), plugin.getRaces().race(player));
        for (Front front : all()) {
            if (front.getOwner() != null && front.getExpiresAt() <= now) neutralize(front, true);
            List<Player> nearby = Bukkit.getOnlinePlayers().stream().filter(player -> front.contains(player.getLocation())).map(player -> (Player) player).toList();
            if (!front.ready() && front.getCapturing() != null) front.stopCapture();
            if (front.ready() && front.getCapturing() == null && activeCapture() == null) {
                List<Player> candidates = nearby.stream().filter(this::fighter)
                        .filter(player -> front.captureContains(player.getLocation()))
                        .filter(player -> races.get(player.getUniqueId()) != null).toList();
                if (!candidates.isEmpty() && candidates.stream().map(player -> races.get(player.getUniqueId())).distinct().count() == 1
                        && !owns(candidates.getFirst(), front)) startCapture(candidates.getFirst(), front);
            }
            boolean contested = false;
            if (front.getCapturing() != null && !front.isCapturePaused()) {
                boolean attacker = false;
                List<Player> occupants = nearby.stream().filter(this::fighter)
                        .filter(player -> front.captureContains(player.getLocation())).toList();
                for (Player player : occupants) {
                    if (front.getCapturing().equals(races.get(player.getUniqueId()))) {
                        attacker = true;
                    } else contested = true;
                }
                if (!attacker && !occupants.isEmpty()
                        && races.get(occupants.getFirst().getUniqueId()) != null
                        && occupants.stream().map(player -> races.get(player.getUniqueId())).distinct().count() == 1) {
                    String race = races.get(occupants.getFirst().getUniqueId());
                    if (owns(occupants.getFirst(), front)) {
                        front.stopCapture();
                        broadcast("&f" + plugin.getRaces().name(race) + " &7apgynė &f" + front.getType().getDisplay() + "&7! Užpuolikai pašalinti iš užėmimo zonos.");
                    } else {
                        front.setCapturing(race);
                        front.setProgress(0);
                        front.setAbsentSeconds(0);
                        broadcast("&f" + plugin.getRaces().name(race) + " &7perėmė &f" + front.getType().getDisplay()
                                + " &7užėmimą! Progresas pradedamas iš naujo. Užėmimo laikas: &f" + Text.time(captureSeconds()));
                        notifyDefenders(front);
                    }
                    contested = false;
                    save();
                } else if (!attacker) {
                    front.setAbsentSeconds(front.getAbsentSeconds() + 1);
                    if (front.getAbsentSeconds() >= Math.max(1, plugin.getConfig().getInt("abandon-seconds", 30))) {
                        broadcast("&f" + front.getType().getDisplay() + " &7užėmimas nutrauktas: užėmimo zonoje nebeliko užpuolikų.");
                        front.stopCapture();
                    }
                } else {
                    front.setAbsentSeconds(0);
                    if (!contested) front.setProgress(front.getProgress() + 1);
                    if (front.getProgress() >= captureSeconds()) capture(front);
                }
            }
            updateBar(front, nearby, contested);
            if (ticks % 30 == 0) ensureNpc(front);
        }
        long window = contractWindow();
        if (announcedWindow != window) {
            if (announcedWindow != -1) {
                for (Player player : Bukkit.getOnlinePlayers()) if (owned(races.get(player.getUniqueId())) > 0)
                    Text.send(plugin, player, "&d» &7Fortų NPC paruošė naujus tiekimo kontraktus.");
            }
            announcedWindow = window;
        }
        plugin.getMenus().closeInvalid();
        plugin.getTrades().closeInvalid();
        plugin.getFortAccess().closeInvalid();
        if (ticks % 30 == 0) save();
    }

    private void capture(Front front) {
        String winner = front.getCapturing();
        front.setBrewingUnlocked(front.getType() == FrontType.MAGIJOS);
        front.setEnchantingUnlocked(front.getType() == FrontType.MAGIJOS);
        front.setOwner(winner);
        front.setExpiresAt(System.currentTimeMillis() + Math.max(1, plugin.getConfig().getInt("control-seconds", 10800)) * 1000L);
        front.stopCapture();
        broadcast("&d✓ &f" + plugin.getRaces().name(winner) + " &7užėmė &f" + front.getType().getDisplay() + "&7! Kontrolė: &f" + Text.time((front.getExpiresAt() - System.currentTimeMillis()) / 1000));
        if (front.getType() == FrontType.MAGIJOS) broadcast("&7Magijos forto bonusas: rasės &fBūrėjai gali gaminti potionus&7, "
                + "o &fEliksyrininkai — naudoti užbūrimo stalą&7. Pagrindiniai profesijų darbai veikia ir be forto.");
        if (owned(winner) == FrontType.values().length) broadcast("&5✦ &f" + plugin.getRaces().name(winner) + " &dDOMINUOJA — valdo visus tris fortus! Atrakinta arsenalo dėžė.");
        save();
    }

    private void neutralize(Front front, boolean announce) {
        front.setOwner(null);
        front.setExpiresAt(0);
        front.setBrewingUnlocked(false);
        front.setEnchantingUnlocked(false);
        if (!announce) {
            front.stopCapture();
            if (front.getType() == FrontType.MAGIJOS) {
                front.setBrewingUnlocked(false);
                front.setEnchantingUnlocked(false);
            }
        }
        if (announce) {
            broadcast("&f" + front.getType().getDisplay() + " &7kontrolės laikas baigėsi. Fortas neutralus ir turi būti užimtas iš naujo.");
            save();
        }
    }

    private void updateBar(Front front, List<Player> nearby, boolean contested) {
        BossBar bar = bars.get(front.getType());
        List<Player> viewers = new ArrayList<>();
        if (front.getCapturing() != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (plugin.getRaces().race(player) != null) viewers.add(player);
            }
        } else {
            viewers.addAll(nearby);
        }
        for (Player player : new ArrayList<>(bar.getPlayers())) if (!viewers.contains(player)) bar.removePlayer(player);
        for (Player player : viewers) if (!bar.getPlayers().contains(player)) bar.addPlayer(player);
        if (front.getCapturing() != null) {
            String state = front.isCapturePaused() ? "ADMINISTRATORIAUS PAUZĖ" : front.getAbsentSeconds() > 0 ? "Nėra užpuolikų" : contested ? "SUSTABDYTA • priešai užėmimo zonoje" : "Užėmimas";
            bar.setTitle(Text.color("&f" + plugin.getRaces().name(front.getCapturing()) + " &dpuola &f" + front.getType().getDisplay()
                    + " &8| &d" + state + " &f" + Text.time(Math.max(0, captureSeconds() - front.getProgress()))));
            bar.setColor(front.isCapturePaused() || contested || front.getAbsentSeconds() > 0 ? BarColor.RED : BarColor.PURPLE);
            bar.setProgress(Math.max(0, Math.min(1, (double) front.getProgress() / captureSeconds())));
        } else {
            long remaining = Math.max(0, (front.getExpiresAt() - System.currentTimeMillis()) / 1000);
            bar.setTitle(Text.color("&d" + front.getType().getDisplay() + " &8| &f" + plugin.getRaces().name(front.getOwner()) + " &8| &7" + (front.getOwner() == null ? "Atsistok užėmimo zonoje" : Text.time(remaining))));
            bar.setColor(front.getOwner() == null ? BarColor.WHITE : BarColor.PURPLE);
            bar.setProgress(front.getOwner() == null ? 0 : Math.max(0, Math.min(1, remaining / (double) Math.max(1, plugin.getConfig().getInt("control-seconds", 10800)))));
        }
    }

    private void broadcast(String message) {
        Bukkit.broadcastMessage(Text.color(plugin.getConfig().getString("prefix", "") + message));
    }

    public double price(Front front, Product product) {
        double price = plugin.getConfig().getDouble("shops." + front.getType().getId() + "." + product.getId() + ".price", product.getDefaultPrice());
        if (!validAmount(price)) return -1;
        return price;
    }

    public void trade(Player player, Front front, Product product, int quantity, boolean fund) {
        if (!access(player, front)) { denied(player); return; }
        if (fund || quantity < 1 || quantity > 64) return;
        Product current = Catalog.products(front.getType()).stream()
                .filter(entry -> entry.getId().equals(product.getId())).findFirst().orElse(null);
        if (current == null) { Text.send(plugin, player, "&7Šios prekės pasiūlymas nebegalioja."); return; }
        if (plugin.getItems().kind(plugin.getItems().create(current)).equals("supply") && !canUseArsenal(player)) {
            arsenalDenied(player);
            return;
        }
        double total = price(front, current) * quantity;
        if (!validAmount(total)) { Text.send(plugin, player, "&7Šios prekės prekyba išjungta."); return; }
        boolean exchanged;
        if (current.isSell()) {
            exchanged = Text.sellForCoins(player, plugin.getItems().create(current), current.getAmount() * quantity, total);
        } else {
            exchanged = Text.payCoins(player, total, plugin.getItems().bundle(current, quantity));
        }
        if (!exchanged) {
            Text.send(plugin, player, current.isSell()
                    ? "&d! &7Trūksta parduodamų daiktų arba vietos smaragdams. Mainai neatlikti."
                    : "&d! &7Trūksta smaragdų arba vietos inventoriuje. Pirkimas neatliktas.");
            return;
        }
        Text.send(plugin, player, "&d✓ &7" + (current.isSell() ? "Parduota" : "Nupirkta") + ": &f"
                + current.getName() + " &7× &f" + quantity + " &8| &7" + Text.money(total) + " smaragdų.");
    }

    private List<ItemStack> arsenalAfter(RaceAccount account, List<ItemStack> inputs) {
        List<ItemStack> next = new ArrayList<>();
        for (ItemStack item : account.getArsenal()) next.add(item.clone());
        for (ItemStack input : inputs) {
            int left = input.getAmount();
            for (ItemStack existing : next) {
                if (!existing.isSimilar(input)) continue;
                int move = Math.min(left, Math.max(0, existing.getMaxStackSize() - existing.getAmount()));
                existing.setAmount(existing.getAmount() + move);
                left -= move;
            }
            while (left > 0) {
                if (next.size() >= 45) return null;
                ItemStack item = input.clone();
                int move = Math.min(left, item.getMaxStackSize());
                item.setAmount(move);
                next.add(item);
                left -= move;
            }
        }
        return next;
    }

    public void depositArsenal(Player player) {
        String race = plugin.getRaces().race(player);
        if (race == null) { Text.send(plugin, player, "&d! &7Nepriklausai rasei."); return; }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir()) { Text.send(plugin, player, "&7Laikyk dedamą daiktą pagrindinėje rankoje."); return; }
        RaceAccount account = account(race);
        List<ItemStack> next = arsenalAfter(account, List.of(held.clone()));
        if (next == null) { Text.send(plugin, player, "&d! &7Rasės arsenalas pilnas."); return; }
        account.getArsenal().clear();
        account.getArsenal().addAll(next);
        player.getInventory().setItemInMainHand(null);
        save();
        Text.send(plugin, player, "&d✓ &7Daiktas įdėtas į rasės arsenalą.");
    }

    public void takeArsenal(Player player, String expectedRace, int slot, ItemStack shown) {
        String race = plugin.getRaces().race(player);
        if (race == null || !race.equals(expectedRace)) return;
        if (!player.hasPermission("eldoriafronts.leader")) { leaderDenied(player); return; }
        List<ItemStack> arsenal = account(race).getArsenal();
        if (slot < 0 || slot >= arsenal.size() || shown == null || !arsenal.get(slot).equals(shown)) {
            Text.send(plugin, player, "&7Arsenalas pasikeitė. Atidaryk jį iš naujo.");
            return;
        }
        ItemStack item = arsenal.get(slot);
        if (!Text.room(player, List.of(item))) { Text.send(plugin, player, "&d! &7Inventorius pilnas."); return; }
        arsenal.remove(slot);
        player.getInventory().addItem(item.clone());
        save();
    }

    public void transferFund(Player player, double amount, boolean withdraw) {
        String race = plugin.getRaces().race(player);
        if (race == null) { Text.send(plugin, player, "&d! &7Nepriklausai rasei."); return; }
        if (!validAmount(amount)) { Text.send(plugin, player, "&d! &7Nurodyk sveiką smaragdų kiekį nuo 1 iki 1 000 000 000 000."); return; }
        if (withdraw && !player.hasPermission("eldoriafronts.leader")) { leaderDenied(player); return; }
        RaceAccount account = account(race);
        if (withdraw) {
            if (account.getBalance() < amount) { Text.send(plugin, player, "&d! &7Rasės fonde nepakanka smaragdų."); return; }
            if (!Text.giveCoins(player, amount)) { Text.send(plugin, player, "&d! &7Inventoriuje nepakanka vietos smaragdams. Fondas nepakeistas."); return; }
            account.setBalance(account.getBalance() - amount);
        } else {
            if (!Text.payCoins(player, amount, List.of())) { Text.send(plugin, player, "&d! &7Trūksta smaragdų arba vietos grąžai."); return; }
            account.setBalance(account.getBalance() + amount);
        }
        save();
        Text.send(plugin, player, "&d✓ &7Pervesta smaragdų: &f" + Text.money(amount) + "&7. Rasės fondas: &f" + Text.money(account.getBalance()) + " smaragdų");
    }

    public boolean awardQuest(Player player, double base) {
        if (!validAmount(base) || !player.isOnline()) return false;
        double bonus = bonus(plugin.getRaces().race(player));
        double total = Math.round(base * (1 + bonus));
        if (!Text.giveCoins(player, total)) {
            Text.send(plugin, player, "&d! &7Atlygis neišmokėtas: inventoriuje nepakanka vietos &f" + Text.money(total) + " &7smaragdų.");
            return false;
        }
        Text.send(plugin, player, "&d✓ &7Užduoties atlygis: &f" + Text.money(total) + " smaragdų &7(fortų bonusas &f+" + Text.money(bonus * 100) + "%&7).");
        return true;
    }

    public static boolean validAmount(double amount) { return Double.isFinite(amount) && amount >= 1 && amount <= 1.0E12 && amount == Math.rint(amount); }

    public void completeContract(Player player, Front front) {
        plugin.getMenus().contracts(player, front);
    }

    public void claimSupply(Player player) {
        String race = plugin.getRaces().race(player);
        if (!arsenalUnlocked(race)) { arsenalDenied(player); return; }
        RaceAccount account = account(race);
        long cooldown = Math.max(60, plugin.getConfig().getLong("supply-crate-cooldown-seconds", 10800)) * 1000L;
        long remaining = account.getLastSupply() + cooldown - System.currentTimeMillis();
        if (remaining > 0) { Text.send(plugin, player, "&7Kita rasės tiekimo dėžė po &f" + Text.time((remaining + 999) / 1000)); return; }
        List<ItemStack> next = arsenalAfter(account, List.of(plugin.getItems().create(Catalog.kind("supply"))));
        if (next == null) { Text.send(plugin, player, "&d! &7Rasės arsenalas pilnas."); return; }
        account.getArsenal().clear();
        account.getArsenal().addAll(next);
        account.setLastSupply(System.currentTimeMillis());
        save();
        Text.send(plugin, player, "&d✓ &7Arsenalo dėžė pristatyta į rasės arsenalą.");
    }

    public void denied(Player player) { Text.send(plugin, player, plugin.getConfig().getString("npc-denied", "&dPrieiga uždrausta.")); }
    public void leaderDenied(Player player) { Text.send(plugin, player, "&8🔒 &7Reikalinga rasės vado teisė: &feldoriafronts.leader&7."); }
}