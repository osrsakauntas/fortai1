package lt.eldoria.fronts;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class FrontCommand implements CommandExecutor, TabCompleter {
    private final EldoriaFronts plugin;

    public FrontCommand(EldoriaFronts plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("atlygis")) {
            if (!admin(sender)) return true;
            if (args.length != 3) { Text.send(plugin, sender, "&f/fortai atlygis <žaidėjas> <bazinė suma> &7— smaragdai su fortų bonusu."); return true; }
            Player target = Bukkit.getPlayerExact(args[1]);
            double amount = amount(args[2]);
            if (target == null || !plugin.awardQuestCoins(target, amount)) Text.send(plugin, sender, "&d! &7Atlygis neišmokėtas: žaidėjas neprisijungęs, neteisingas sveikas smaragdų kiekis arba inventoriuje nepakanka vietos.");
            else Text.send(plugin, sender, "&d✓ &7Užduoties atlygis išmokėtas žaidėjui &f" + target.getName());
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!admin(sender)) return true;
            plugin.reloadConfig();
            plugin.getMenus().closeAll();
            Text.send(plugin, sender, "&d✓ &7Konfigūracija perkrauta; fortų nuosavybė ir rasės fondai nepakeisti.");
            return true;
        }
        if (!(sender instanceof Player player)) { help(sender); return true; }
        if (args.length == 0) { plugin.getMenus().overview(player); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "admin", "valdymas" -> {
                if (admin(player)) plugin.getAdminMenus().home(player);
                return true;
            }
            case "pagalba", "help" -> { help(player); return true; }
            case "info", "bonusai" -> { raceInfo(player); return true; }
            case "tiekimas" -> { plugin.getFronts().claimSupply(player); return true; }
            case "kontraktai" -> { plugin.getMenus().contracts(player, null); return true; }
            case "arsenalas" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("ideti")) plugin.getFronts().depositArsenal(player);
                else plugin.getMenus().arsenal(player);
                return true;
            }
            case "fondas" -> {
                String race = plugin.getRaces().race(player);
                if (race == null) { Text.send(plugin, player, "&d! &7Nepriklausai rasei."); return true; }
                if (args.length == 3 && (args[1].equalsIgnoreCase("ideti") || args[1].equalsIgnoreCase("isimti")))
                    plugin.getFronts().transferFund(player, amount(args[2]), args[1].equalsIgnoreCase("isimti"));
                else {
                    Text.send(plugin, player, "&7Rasės fondas: &f" + Text.money(plugin.getFronts().account(race).getBalance()) + " smaragdų");
                    Text.send(plugin, player, "&f/fortai fondas ideti|isimti <suma>");
                }
                return true;
            }
            default -> { }
        }
        FrontType type = FrontType.find(args[0]);
        if (type == null) { help(player); return true; }
        Front front = plugin.getFronts().get(type);
        if (args.length == 1) { frontInfo(player, front); return true; }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "info" -> frontInfo(player, front);
            case "parduotuve" -> plugin.getMenus().shop(player, front);
            case "uzimti" -> plugin.getFronts().startCapture(player, front);
            case "kontraktas", "kontraktai" -> plugin.getMenus().contracts(player, front);
            case "pirkti" -> Text.send(plugin, player, "&7Pirkimas komandomis išjungtas. Prieik prie forto NPC ir prekiauk tiesiogiai.");
            case "sukurti" -> {
                if (!admin(player)) return true;
                Text.send(plugin, player, "&d» &f" + type.getDisplay() + " &7paruoštas nustatymui. Jo pavadinimas nekeičiamas.");
                Text.send(plugin, player, "&7Pažymėk forto teritoriją: &f/fortas " + type.getId() + " teritorija pos1 &7ir &fpos2&7.");
                Text.send(plugin, player, "&7Jos viduje pažymėk užėmimo zoną: &f/fortas " + type.getId() + " uzemimas pos1 &7ir &fpos2&7, tada nustatyk &fnpc&7.");
                Text.send(plugin, player, "&7Visus kampus ir NPC taip pat nustatysi per &f/fortas admin&7.");
            }
            case "pos1", "pos2" -> {
                if (!admin(player)) return true;
                plugin.getFronts().setCorner(player, front, args[1].equalsIgnoreCase("pos1"));
            }
            case "npc" -> {
                if (!admin(player)) return true;
                plugin.getFronts().placeNpc(player, front);
            }
            case "teritorija", "uzemimas" -> {
                if (!admin(player)) return true;
                if (args.length != 3 || !(args[2].equalsIgnoreCase("pos1") || args[2].equalsIgnoreCase("pos2"))) {
                    Text.send(plugin, player, "&f/fortas " + type.getId() + " " + args[1] + " pos1|pos2 &7— pažymi tavo dabartinę vietą.");
                    return true;
                }
                boolean first = args[2].equalsIgnoreCase("pos1");
                if (args[1].equalsIgnoreCase("uzemimas")) plugin.getFronts().setCaptureCorner(player, front, first);
                else plugin.getFronts().setCorner(player, front, first);
            }
            case "tp" -> {
                if (!admin(player)) return true;
                if (front.getNpcLocation() == null || front.getNpcLocation().getWorld() == null) Text.send(plugin, player, "&7NPC vieta dar nenustatyta.");
                else player.teleport(front.getNpcLocation());
            }
            case "isvalyti" -> {
                if (!admin(player)) return true;
                if (args.length != 3 || !args[2].equalsIgnoreCase("patvirtinti")) {
                    Text.send(plugin, player, "&d! &7Bus pašalintos abi šio forto teritorijos, NPC ir savininkas. Patvirtink: &f/fortas " + type.getId() + " isvalyti patvirtinti");
                    return true;
                }
                plugin.getFronts().reset(front);
                Text.send(plugin, player, "&d✓ &7Forto nustatymai išvalyti. Pavadinimas ir prekių sąrašas nepakeisti.");
            }
            default -> help(player);
        }
        return true;
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("eldoriafronts.admin")) return true;
        Text.send(plugin, sender, "&8🔒 &7Reikalinga administratoriaus teisė: &feldoriafronts.admin&7.");
        return false;
    }

    private double amount(String input) {
        try {
            double value = Double.parseDouble(input.replace(',', '.'));
            return FrontManager.validAmount(value) ? value : -1;
        } catch (NumberFormatException exception) { return -1; }
    }

    private void raceInfo(Player player) {
        String race = plugin.getRaces().race(player);
        if (race == null) { Text.send(plugin, player, "&7Pirmiausia pasirink rasę rasių papildinyje."); return; }
        int count = plugin.getFronts().owned(race);
        Text.send(plugin, player, "&d&l" + plugin.getRaces().name(race));
        Text.send(plugin, player, "&7Valdomi fortai: &f" + count + "/" + FrontType.values().length + " &8• &7Užduočių smaragdų bonusas: &f+" + Text.money(plugin.getFronts().bonus(race) * 100) + "%");
        Text.send(plugin, player, "&7Rasės fondas: &f" + Text.money(plugin.getFronts().account(race).getBalance()) + " smaragdų");
        Text.send(plugin, player, "&7Arsenalo dėžė: &f" + (count == FrontType.values().length ? "Prieinama (/fortai tiekimas)" : "Reikia visų 3 fortų"));
        Text.send(plugin, player, "&7Dominavimo statusas: &f" + (count == FrontType.values().length ? "AKTYVUS" : "Neaktyvus"));
    }

    private void frontInfo(CommandSender sender, Front front) {
        FrontType type = front.getType();
        Text.send(plugin, sender, "&d&l" + type.getDisplay() + " &8— &f" + type.getPlace());
        Text.send(plugin, sender, "&7NPC: &f" + type.getNpc() + " &8• &7Įrengtas: &f" + (front.ready() ? "Taip" : "Ne"));
        for (String benefit : plugin.getFronts().benefits(front)) if (!benefit.isBlank()) Text.send(plugin, sender, benefit);
        if (front.hasRegion()) {
            Text.send(plugin, sender, "&dForto teritorija &8| &7Pasaulis: &f" + front.getPos1().getWorld().getName());
            Text.send(plugin, sender, "&7Pos1: &f" + coordinates(front.getPos1()) + " &8| &7Pos2: &f" + coordinates(front.getPos2()));
        }
        if (front.hasCaptureRegion()) {
            Text.send(plugin, sender, "&dUžėmimo zona &8| &7Pos1: &f" + coordinates(front.getCapturePos1())
                    + " &8| &7Pos2: &f" + coordinates(front.getCapturePos2()));
            Text.send(plugin, sender, "&7Užėmimas prasideda automatiškai atsistojus šioje zonoje.");
        }
        String owner = front.getExpiresAt() > System.currentTimeMillis() ? front.getOwner() : null;
        Text.send(plugin, sender, "&7Valdo: &f" + plugin.getRaces().name(owner) + " &8• &7Liko: &f" + (owner == null ? "00:00:00" : Text.time((front.getExpiresAt() - System.currentTimeMillis()) / 1000)));
        if (front.getCapturing() != null) Text.send(plugin, sender, "&7Užiminėja: &f" + plugin.getRaces().name(front.getCapturing()) + " &8• &f" + Text.time(plugin.getFronts().captureSeconds() - front.getProgress()));
        Text.send(plugin, sender, "&f/fortai " + type.getId() + " uzimti|parduotuve|kontraktas");
        if (sender.hasPermission("eldoriafronts.admin")) {
            Text.send(plugin, sender, "&7Nustatyta: &fpos1 " + mark(front.getPos1() != null) + " &8/ &fpos2 " + mark(front.getPos2() != null)
                    + " &8/ &fnpc " + mark(front.getNpcLocation() != null) + " &8/ &fužėmimo zona " + mark(front.hasCaptureRegion()));
            Text.send(plugin, sender, "&f/fortas " + type.getId() + " teritorija|uzemimas pos1|pos2");
            Text.send(plugin, sender, "&f/fortas admin &8— &7abiejų teritorijų ir NPC valdymas");
        }
    }

    private String coordinates(org.bukkit.Location location) {
        return location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    private String mark(boolean state) { return state ? "&d✓" : "&8✗"; }

    private void help(CommandSender sender) {
        Text.send(plugin, sender, "&d&lELDORIA • FORTŲ SISTEMA");
        Text.send(plugin, sender, "&f/fortai &8— &7fortų meniu");
        Text.send(plugin, sender, "&f/fortas &8— &7ta pati fortų sistema; veikia ir /fortai");
        Text.send(plugin, sender, "&f/fortai <kalvystes|uosto|magijos> [info|uzimti|parduotuve|kontraktas]");
        Text.send(plugin, sender, "&7Prekybos GUI atidaromas tik paspaudus forto NPC. Komandomis galima tik prekių peržiūra.");
        Text.send(plugin, sender, "&f/fortai info &8— &7rasės fortai ir bonusai");
        Text.send(plugin, sender, "&f/fortai fondas [ideti|isimti <suma>] &8— &7įdėti / atsiimti smaragdus");
        Text.send(plugin, sender, "&f/fortai arsenalas [ideti] &8— &7bendri rasės daiktai valdant visus 3 fortus");
        Text.send(plugin, sender, "&f/fortai tiekimas &8— &7trijų fortų arsenalo dėžė");
        Text.send(plugin, sender, "&f/fortai kontraktai &8— &7asmeninės užduotys ir smaragdų atlygiai");
        if (sender.hasPermission("eldoriafronts.admin")) {
            Text.send(plugin, sender, "&f/fortas admin &8— &7visas administravimas per GUI");
            Text.send(plugin, sender, "&f/fortas <fortas> teritorija pos1|pos2 &8— &7bendros forto ribos");
            Text.send(plugin, sender, "&f/fortas <fortas> uzemimas pos1|pos2 &8— &7užėmimo zona forto viduje");
            Text.send(plugin, sender, "&f/fortas <fortas> sukurti|pos1|pos2|npc|tp");
            Text.send(plugin, sender, "&f/fortai <fortas> isvalyti patvirtinti");
            Text.send(plugin, sender, "&f/fortai atlygis <žaidėjas> <bazinė suma> &8— &7smaragdai su fortų bonusu");
            Text.send(plugin, sender, "&f/fortai reload");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            for (FrontType type : FrontType.values()) options.add(type.getId());
            options.addAll(List.of("info", "pagalba", "fondas", "arsenalas", "tiekimas", "kontraktai"));
            if (sender.hasPermission("eldoriafronts.admin")) options.addAll(List.of("admin", "valdymas", "atlygis", "reload"));
        } else if (args.length == 2) {
            if (FrontType.find(args[0]) != null) {
                options.addAll(List.of("info", "uzimti", "parduotuve", "kontraktas"));
                if (sender.hasPermission("eldoriafronts.admin")) options.addAll(List.of("sukurti", "teritorija", "uzemimas", "pos1", "pos2", "npc", "tp", "isvalyti"));
            } else if (args[0].equalsIgnoreCase("fondas")) options.addAll(List.of("ideti", "isimti"));
            else if (args[0].equalsIgnoreCase("arsenalas")) options.add("ideti");
            else if (args[0].equalsIgnoreCase("atlygis") && sender.hasPermission("eldoriafronts.admin"))
                Bukkit.getOnlinePlayers().forEach(player -> options.add(player.getName()));
        } else if (args.length == 3 && FrontType.find(args[0]) != null) {
            if (args[1].equalsIgnoreCase("isvalyti") && sender.hasPermission("eldoriafronts.admin")) options.add("patvirtinti");
            if ((args[1].equalsIgnoreCase("teritorija") || args[1].equalsIgnoreCase("uzemimas"))
                    && sender.hasPermission("eldoriafronts.admin")) options.addAll(List.of("pos1", "pos2"));
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}