package org.Cry_Legende.sHVisualizer;

import org.Cry_Legende.socle.PontServeur;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/** Des entités montrées à des joueurs sans qu'elles existent dans le monde : leurs paquets, fabriqués par le serveur (voir {@link PontServeur}). */
final class Pont {

    private final PontServeur serveur;

    private Pont(PontServeur serveur) {
        this.serveur = serveur;
    }

    /** @throws ReflectiveOperationException quand ce serveur n'expose pas ce qu'il faut */
    static Pont creer() throws ReflectiveOperationException {
        PontServeur serveur = PontServeur.creer();
        return new Pont(serveur);
    }

    /** L'objet serveur d'une entité. */
    Object handle(Entity entite) {
        return serveur.handle(entite);
    }

    /** Paquet d'apparition d'une entité à un endroit. « donnee » : la face d'un cadre, 0 pour un display. */
    Object apparition(Object handle, int id, UUID uuid, double x, double y, double z, float pitch, float yaw, int donnee) {
        return serveur.apparition(serveur.type(handle), id, uuid, x, y, z, pitch, yaw, donnee, 0.0d);
    }

    /** Un cadre réglé hors du monde ne réveille aucun bloc voisin et ne joue aucun son. */
    void horsDuMonde(Entity entite) {
        serveur.horsDuMonde(serveur.handle(entite));
    }

    /**
     * Fait bouger le bras d'un joueur pour ceux qui le regardent, pas pour lui : dans sa propre vue, l'objet qu'il tient
     * en main traverserait l'écran derrière son menu à chaque clic.
     */
    void geste(Player joueur) {
        serveur.gesteDuJoueur(joueur);
    }

    /** Ce serveur sait-il montrer le geste du bras aux autres joueurs seulement ? */
    boolean gestePossible() {
        return serveur.sait(PontServeur.Savoir.GESTE_DU_JOUEUR);
    }

    /** Tout ce qui distingue l'entité d'une entité neuve de son type : ce que reçoit un joueur qui la découvre. */
    List<?> valeurs(Object handle) {
        return serveur.valeurs(handle);
    }

    /** [Tout sauf l'objet que l'entité montre, cet objet] : un display reçoit son objet après son apparition, jamais avec. */
    List<?>[] separer(List<?> valeurs) {
        return serveur.separer(valeurs);
    }

    /** Ce qui a changé depuis le dernier appel : ce que reçoivent les joueurs qui voient déjà l'entité. */
    List<?> changements(Object handle) {
        return serveur.changements(handle);
    }

    /** Un paquet de données, null s'il n'y a rien dedans. */
    Object donnees(int id, List<?> valeurs) {
        return serveur.donnees(id, valeurs);
    }

    Object retrait(int... ids) {
        return serveur.retrait(ids);
    }

    /** Plusieurs paquets que le client applique dans la même image. La liste est gardée telle quelle : ne plus y toucher. */
    Object lot(List<Object> paquets) {
        return serveur.lot(paquets);
    }

    /** Ce serveur sait-il déplacer une entité montrée ? */
    boolean deplace() {
        return serveur.sait(PontServeur.Savoir.TELEPORTER);
    }

    /** Paquet qui place une entité montrée à un endroit. */
    Object deplacement(int id, double x, double y, double z) {
        return serveur.teleportation(id, x, y, z, 0f, 0f);
    }

    /** La connexion d'un joueur, à garder le temps de sa session ; null s'il n'en a pas encore. */
    Object connexion(Player joueur) {
        return serveur.connexion(joueur);
    }

    void envoyer(Object connexion, Object paquet) {
        serveur.envoyer(connexion, paquet);
    }
}
