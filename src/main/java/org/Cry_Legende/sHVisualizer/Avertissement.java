package org.Cry_Legende.sHVisualizer;

import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.Cry_Legende.socle.DialogBlindness;
import org.Cry_Legende.socle.ViaSupport;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.List;

/**
 * Avant de réduire ses effets visuels, le joueur lit ce qu'il va perdre et confirme : une fenêtre native, ou une ligne cliquable dans le chat
 * pour un client trop ancien.
 */
final class Avertissement implements Listener {

    /** Première version (1.21.6) qui sait afficher une fenêtre native. */
    private static final int PROTOCOLE = 771;
    private static final int LARGEUR = 320;
    private static final int LARGEUR_BOUTON = 200;
    private static final Key REDUIRE = Key.key("shvisualizer", "reduire");

    private final SHVisualizer plugin;
    private final DialogBlindness aveuglement;

    Avertissement(SHVisualizer plugin) {
        this.plugin = plugin;
        this.aveuglement = new DialogBlindness(plugin, true);
    }

    void arreter() {
        aveuglement.shutdown();
    }

    void ouvrir(Player joueur) {
        // le menu d'où il vient resterait derrière la fenêtre, avec l'ancien état de son bouton
        joueur.closeInventory();
        Textes t = plugin.textes();
        int protocole = ViaSupport.protocol(joueur);
        if (protocole != 0 && protocole < PROTOCOLE) {
            for (String ligne : t.liste("avertissement.chat")) {
                joueur.sendMessage(Textes.composant(ligne));
            }
            joueur.sendMessage(Textes.composant(t.texte("avertissement.chat-confirmer")).clickEvent(ClickEvent.runCommand("/visuels confirmer")));
            return;
        }
        List<DialogBody> corps = t.liste("avertissement.texte").stream()
                .<DialogBody>map(p -> DialogBody.plainMessage(Textes.composant(p), LARGEUR)).toList();
        ActionButton reduire = ActionButton.builder(Textes.composant(t.texte("avertissement.reduire"))).width(LARGEUR_BOUTON)
                .action(DialogAction.customClick(REDUIRE, null)).build();
        ActionButton garder = ActionButton.builder(Textes.composant(t.texte("avertissement.garder"))).width(LARGEUR_BOUTON)
                .action(DialogBlindness.closeAction()).build();
        DialogBase base = DialogBase.builder(Component.empty()).canCloseWithEscape(true).body(corps).build();
        aveuglement.show(joueur, Dialog.create(f -> f.empty().base(base).type(DialogType.multiAction(List.of(reduire), garder, 1))));
    }

    /** Ce clic n'a aucun pouvoir particulier : il fait ce que « /visuels confirmer » fait pour soi. */
    @EventHandler
    public void clic(PlayerCustomClickEvent e) {
        if (!e.getIdentifier().equals(REDUIRE) || !(e.getCommonConnection() instanceof PlayerGameConnection c)) {
            return;
        }
        Player joueur = c.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (joueur.isConnected() && joueur.hasPermission("shvisualizer.visuels") && plugin.voit(joueur)) {
                plugin.regler(joueur, false);
            }
        });
    }
}
