package org.Cry_Legende.sHVisualizer;

/**
 * Fait tourner un objet flottant sur lui-même. Le serveur n'envoie qu'un angle de temps en temps ; le jeu du joueur
 * tourne l'objet jusque-là, sans rien recevoir entre deux. Rien n'est envoyé tant que personne ne regarde.
 */
final class Tournant {

    private static final float TOUR = (float) (Math.PI * 2);

    private final Moteur moteur;
    private final Scene scene;
    private final Affichage affichage;
    private final Reglages.Flottant reglage;
    private final float taille;
    float angle;
    /** Hauteur ajoutée à la pose : l'objet de la table d'enchantement monte et redescend. */
    float hauteur;
    /** En pause pendant qu'une autre animation déplace l'objet : deux glissements à la fois se gêneraient. */
    boolean pause;
    boolean fini;
    /** Tick où l'objet atteint « angle », et numéro de la suite de pas en cours : une reprise abandonne la précédente. */
    private long arrivee;
    private int suite;

    Tournant(Moteur moteur, Scene scene, Affichage affichage, Reglages.Flottant reglage, float angle, float taille) {
        this.moteur = moteur;
        this.scene = scene;
        this.affichage = affichage;
        this.reglage = reglage;
        this.angle = angle;
        this.taille = taille;
        if (reglage.rotation() > 0) {
            moteur.apres(2, () -> pas(0));
        }
    }

    /** De combien il tourne en un tick. */
    float parTick() {
        return (float) Math.toRadians(reglage.rotation());
    }

    /** Une autre animation prend l'objet : elle le fait tourner à la même allure, à partir de l'angle rendu. */
    float prendre() {
        pause = true;
        return angle - parTick() * Math.max(0, arrivee - moteur.tick());
    }

    /** L'autre animation est finie et a laissé l'objet à cet angle : il continue de tourner aussitôt. */
    void reprendre(float angle) {
        this.angle = angle % TOUR;
        pause = false;
        if (reglage.rotation() > 0) {
            pas(++suite);
        }
    }

    private void pas(int suite) {
        if (fini || scene.fermee || suite != this.suite) {
            return;
        }
        if (!pause && !scene.spectateurs.isEmpty()) {
            angle = (angle + (float) Math.toRadians(reglage.rotation() * reglage.pas())) % TOUR;
            affichage.display().setTransformation(Poses.flottant(0, hauteur, 0, angle, taille));
            affichage.relancer(reglage.pas());
            scene.envoyer(affichage);
            arrivee = moteur.tick() + reglage.pas();
        }
        moteur.apres(reglage.pas(), () -> pas(suite));
    }
}
