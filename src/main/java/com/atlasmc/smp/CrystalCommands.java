package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /kristal [oyuncu] | ver <oyuncu> <miktar> | (admin) ekle/al/ayarla <oyuncu> <miktar> */
public final class CrystalCommands implements CommandExecutor, TabCompleter {

    private final CrystalManager crystals;
    private final EconomyManager eco;
    private final Messages msg;

    public CrystalCommands(CrystalManager crystals, EconomyManager eco, Messages msg) {
        this.crystals = crystals;
        this.eco = eco;
        this.msg = msg;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player p)) { msg.send(sender, "players-only"); return true; }
            msg.send(p, "crystal-self", "amount", CrystalManager.format(crystals.get(p.getUniqueId())));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "ver", "pay" -> give(sender, args);
            case "ekle", "add", "al", "take", "ayarla", "set" -> admin(sender, sub, args);
            default -> {
                UUID id = eco.find(args[0]);
                if (id == null) { msg.send(sender, "player-not-found"); return true; }
                msg.send(sender, "crystal-other", "player", eco.name(id), "amount", CrystalManager.format(crystals.get(id)));
            }
        }
        return true;
    }

    private void give(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg.send(sender, "players-only"); return; }
        if (args.length < 3) { msg.send(p, "crystal-usage"); return; }
        UUID target = eco.find(args[1]);
        if (target == null) { msg.send(p, "player-not-found"); return; }
        if (target.equals(p.getUniqueId())) { msg.send(p, "pay-self"); return; }
        long amount = CrystalManager.parse(args[2]);
        if (amount < 0) { msg.send(p, "crystal-invalid"); return; }
        if (!crystals.take(p.getUniqueId(), amount)) {
            msg.send(p, "not-enough-crystals", "amount", CrystalManager.format(amount));
            return;
        }
        crystals.add(target, amount);
        msg.send(p, "crystal-sent", "player", eco.name(target), "amount", CrystalManager.format(amount));
        Player tp = Bukkit.getPlayer(target);
        if (tp != null) msg.send(tp, "crystal-received", "player", p.getName(), "amount", CrystalManager.format(amount));
    }

    private void admin(CommandSender sender, String sub, String[] args) {
        if (!sender.hasPermission("atlas.admin")) { msg.send(sender, "no-permission"); return; }
        if (args.length < 3) { msg.send(sender, "crystal-usage"); return; }
        UUID target = eco.find(args[1]);
        if (target == null) { msg.send(sender, "player-not-found"); return; }
        boolean isSet = sub.equals("ayarla") || sub.equals("set");
        long amount = (isSet && args[2].equals("0")) ? 0 : CrystalManager.parse(args[2]);
        if (amount < 0) { msg.send(sender, "crystal-invalid"); return; }
        switch (sub) {
            case "ekle", "add" -> crystals.add(target, amount);
            case "al", "take" -> crystals.set(target, crystals.get(target) - amount);
            default -> crystals.set(target, amount);
        }
        msg.send(sender, "crystal-admin-done", "player", eco.name(target), "amount", CrystalManager.format(crystals.get(target)));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("ver", "ekle", "al", "ayarla").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }
}
