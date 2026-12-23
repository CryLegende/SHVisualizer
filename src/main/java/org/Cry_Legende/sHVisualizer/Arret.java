package org.Cry_Legende.sHVisualizer;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.util.BoundingBox;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pourquoi un spawner est arrêté. Rien n'est demandé à un autre plugin : la raison est cherchée comme le jeu décide d'une
 * apparition, avec les réglages que le spawner porte (portée, mobs autour, rayon), dans l'ordre où il les vérifie. Fil
 * principal seulement, et seulement pour un spawner qu'un joueur regarde arrêté.
 */
enum Arret {

    /** Les joueurs à portée sont tous AFK : le serveur ne les compte plus pour les apparitions. */
    AFK,
    /** Aucun joueur à la portée de ce spawner. */
    LOIN,
    /** Trop de mobs du même genre autour de lui. */
    MOBS,
    /** Pas de place pour son mob autour de lui. */
    PLACE,
    /** Ses apparitions sont annulées, par un réglage de l'île par exemple. */
    REFUS,
    /** Prêt, avec de la place, et pourtant rien n'apparaît. */
    AUTRE,
    /** Son compte ne bouge pas alors qu'un joueur devrait le faire tourner : la barre est grise, rien n'est affirmé. */
    INCONNU;

    /** Clé de messages.yml sous « spawner.arret ». */
    String cle() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Une raison et les nombres qui l'expliquent.
     *
     * @param portee  distance à laquelle un joueur le fait tourner
     * @param mobs    mobs du même genre autour de lui
     * @param maximum nombre de mobs à partir duquel il s'arrête
     * @param rayon   distance à laquelle ses mobs apparaissent
     */
    record Raison(Arret arret, int portee, int mobs, int maximum, int rayon) {
    }

    /** Places essayées au hasard, comme le fait le spawner, avant de dire qu'il n'y en a pas. */
    private static final int ESSAIS = 12;
    /** Un slime de spawner naît de toutes les tailles : le jeu lui cherche une place quatre fois plus grande que le petit. */
    private static final double SLIME = 4;
    /** Largeur et hauteur de chaque mob, mesurées une fois sur un mob jamais posé dans le monde. */
    private static final Map<EntityType, double[]> TAILLES = new EnumMap<>(EntityType.class);

    /**
     * @param autour des joueurs qui le voient, regardés d'abord
     * @param pret   vrai s'il a fini son compte et que rien n'apparaît, faux si son compte ne bouge pas
     */
    static Raison chercher(World monde, int x, int y, int z, CreatureSpawner sp, List<Vue> autour, boolean pret, Location tampon) {
        int portee = sp.getRequiredPlayerRange();
        if (!sp.isActivated()) {
            boolean afk = false;
            for (int i = 0; i < autour.size() && !afk; i++) {
                afk = afk(autour.get(i).joueur, monde, x, y, z, portee, tampon);
            }
            if (!afk) {
                // aucun de ceux qui le voient n'est AFK à sa portée : un autre l'est peut-être, sans voir les affichages
                for (Player p : monde.getPlayers()) {
                    if (afk(p, monde, x, y, z, portee, tampon)) {
                        afk = true;
                        break;
                    }
                }
            }
            return new Raison(afk ? AFK : LOIN, portee, 0, 0, 0);
        }
        if (!pret) {
            return new Raison(INCONNU, portee, 0, 0, 0);
        }
        EntityType type = sp.getSpawnedType();
        Class<? extends Entity> genre = type == null ? null : type.getEntityClass();
        if (genre == null) {
            return new Raison(AUTRE, portee, 0, 0, 0);
        }
        int rayon = sp.getSpawnRange(), maximum = sp.getMaxNearbyEntities();
        int mobs = monde.getNearbyEntities(new BoundingBox(x - rayon, y - rayon, z - rayon, x + 1 + rayon, y + 1 + rayon, z + 1 + rayon),
                genre::isInstance).size();
        if (mobs >= maximum) {
            return new Raison(MOBS, portee, mobs, maximum, rayon);
        }
        return new Raison(libre(monde, x, y, z, rayon, taille(monde, type, genre)) ? AUTRE : PLACE, portee, 0, 0, rayon);
    }

    /** Ce joueur est à portée du spawner, mais le serveur ne le compte plus pour les apparitions : il est AFK. */
    private static boolean afk(Player p, World monde, int x, int y, int z, int portee, Location tampon) {
        if (p.getAffectsSpawning() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        Location l = p.getLocation(tampon);
        double dx = l.getX() - x - 0.5, dy = l.getY() - y - 0.5, dz = l.getZ() - z - 0.5;
        return l.getWorld() == monde && dx * dx + dy * dy + dz * dz < (double) portee * portee;
    }

    /** Y a-t-il une place pour ce mob ? Tirée comme le spawner tire la sienne ; rien n'est chargé pour le savoir. */
    private static boolean libre(World monde, int x, int y, int z, int rayon, double[] taille) {
        ThreadLocalRandom h = ThreadLocalRandom.current();
        double demi = taille[0] / 2;
        for (int i = 0; i < ESSAIS; i++) {
            double px = x + 0.5 + (h.nextDouble() - h.nextDouble()) * rayon, py = y + h.nextInt(3) - 1.0,
                    pz = z + 0.5 + (h.nextDouble() - h.nextDouble()) * rayon;
            if (monde.isChunkLoaded((int) Math.floor(px) >> 4, (int) Math.floor(pz) >> 4)
                    && !monde.hasCollisionsIn(new BoundingBox(px - demi, py, pz - demi, px + demi, py + taille[1], pz + demi))) {
                return true;
            }
        }
        return false;
    }

    private static double[] taille(World monde, EntityType type, Class<? extends Entity> genre) {
        return TAILLES.computeIfAbsent(type, k -> {
            try {
                Entity e = monde.createEntity(new Location(monde, 0, 0, 0), genre);
                double facteur = e instanceof Slime ? SLIME / Math.max(1, ((Slime) e).getSize()) : 1;
                return new double[] {e.getWidth() * facteur, e.getHeight() * facteur};
            } catch (RuntimeException e) {
                // un mob que le serveur ne fabrique pas à part : la taille d'un joueur
                return new double[] {0.6, 1.8};
            }
        });
    }
}
