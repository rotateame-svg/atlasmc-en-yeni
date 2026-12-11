package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class EconomyCommands implements CommandExecutor, TabCompleter {

    private final EconomyManager eco;
    private final Messages msg;

    public EconomyCommands(EconomyManager eco, Messages msg) {
        this.eco = eco;
        this.msg = msg;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "balance" -> balance(sender, args);
            case "pay" -> pay(sender, args);
            case "baltop" -> baltop(sender);
            default -> { return false; }
        }
        return true;
    }

    private void balance(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player p)) { msg.send(sender, "players-only"); return; }
            msg.send(p, "balance-self", "amount", EconomyManager.format(eco.get(p.getUniqueId())));
            return;
        }
        UUID id = eco.find(args[0]);
        if (id == null) { msg.send(sender, "player-not-found"); return; }
        msg.send(sender, "balance-other", "player", eco.name(id), "amount", EconomyManager.format(eco.get(id)));
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { msg.send(sender, "players-only"); return; }
        if (args.length < 2) { msg.send(p, "pay-usage"); return; }
        UUID target = eco.find(args[0]);
        if (target == null) { msg.send(p, "player-not-found"); return; }
        if (target.equals(p.getUniqueId())) { msg.send(p, "pay-self"); return; }
        double amount = EconomyManager.parse(args[1]);
        if (amount < 0) { msg.send(p, "invalid-amount"); return; }
        if (!eco.withdraw(p.getUniqueId(), amount)) {
            msg.send(p, "not-enough-money", "amount", EconomyManager.format(amount));
            return;
        }
        eco.deposit(target, amount);
        msg.send(p, "pay-sent", "player", eco.name(target), "amount", EconomyManager.format(amount));
        Player tp = Bukkit.getPlayer(target);
        if (tp != null) msg.send(tp, "pay-received", "player", p.getName(), "amount", EconomyManager.format(amount));
    }

    private void baltop(CommandSender sender) {
        int size = Math.max(1, Bukkit.getPluginManager().getPlugin("AtlasSMP").getConfig().getInt("economy.baltop-size", 10));
        msg.send(sender, "baltop-header");
        int rank = 1;
        for (Map.Entry<UUID, Double> e : eco.top(size)) {
            msg.send(sender, "baltop-line", "rank", rank++, "player", eco.name(e.getKey()), "amount", EconomyManager.format(e.getValue()));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String n = command.getName().toLowerCase(Locale.ROOT);
        if (args.length == 1 && (n.equals("balance") || n.equals("pay"))) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }
}
