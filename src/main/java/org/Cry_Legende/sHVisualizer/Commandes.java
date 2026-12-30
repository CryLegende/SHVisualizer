package org.Cry_Legende.sHVisualizer;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /visuels pour les joueurs, /shvisualizer pour l'administration. */
final class Commandes implements TabExecutor {

    private static final List<String> SOUS_COMMANDES = List.of("reload", "info", "ask", "on", "off");

    private final SHVisualizer plugin;

    Commandes(SHVisualizer plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Textes textes = plugin.textes();
        if (command.getName().equals("visuels")) {
            if (!(sender instanceof Player p)) {
                textes.envoyer(sender, "joueur-seulement");
            } else if (!plugin.voit(p)) {
                plugin.regler(p, true);
            } else if (args.length > 0 && args[0].equalsIgnoreCase("confirmer")) {
                plugin.regler(p, false);
            } else {
                plugin.avertir(p);
            }
            return true;
        }
        String sous = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        List<String> permises = permises(sender);
        if (!permises.contains(sous)) {
            if (permises.isEmpty() || SOUS_COMMANDES.contains(sous)) {
                textes.envoyer(sender, "pas-la-permission");
            } else {
                textes.envoyer(sender, "usage", "sous-commandes", String.join("|", permises));
            }
            return true;
        }
        switch (sous) {
            case "reload" -> plugin.recharger(sender);
            case "info" -> plugin.info(sender);
            default -> {
                // ask|on|off <joueur> : ce que fait le menu des paramètres quand le joueur clique (ask demande avant de réduire)
                if (args.length < 2) {
                    textes.envoyer(sender, "usage-joueur", "sous-commande", sous);
                    return true;
                }
                Player cible = Bukkit.getPlayerExact(args[1]);
                if (cible == null) {
                    textes.envoyer(sender, "joueur-absent", "joueur", args[1]);
                } else if (sous.equals("ask")) {
                    if (plugin.voit(cible)) {
                        plugin.avertir(cible);
                    }
                } else {
                    plugin.regler(cible, sous.equals("on"));
                }
            }
        }
        return true;
    }

    private static List<String> permises(CommandSender sender) {
        List<String> out = new ArrayList<>();
        for (String s : SOUS_COMMANDES) {
            if (sender.hasPermission("shvisualizer.admin." + s)) {
                out.add(s);
            }
        }
        return out;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> out = new ArrayList<>();
        if (!command.getName().equals("shvisualizer")) {
            return out;
        }
        if (args.length == 1) {
            for (String s : permises(sender)) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && List.of("ask", "on", "off").contains(args[0].toLowerCase(Locale.ROOT))
                && sender.hasPermission("shvisualizer.admin." + args[0].toLowerCase(Locale.ROOT))) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
