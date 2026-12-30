package org.Cry_Legende.sHVisualizer;

import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;

import java.util.function.IntFunction;

/**
 * La liste des blocs à contenu (panneaux, bannières, têtes, étagères…) d'un paquet de chunk, lue et raccourcie sur place, sans
 * toucher au terrain ni à la lumière. Un bloc ôté de la liste reste dans le chunk du joueur, mais son jeu n'a rien à dessiner pour lui.
 */
final class PaquetChunk {

    /** Ce que devient un type de bloc à contenu loin du joueur. */
    enum Sort {
        /** Le bloc entier est dessiné d'après son contenu : il disparaît (panneau, bannière, tête). */
        DISPARAIT,
        /** Le bloc reste, ce qu'il montre disparaît (étagère, enclos d'un spawner, livre d'une table d'enchantement). */
        SE_VIDE
    }

    /** Un bloc à contenu qui peut être allégé : sa place dans le chunk et son sort. */
    record Contenu(int xz, int y, Sort sort) {
        int x(int cx) {
            return (cx << 4) + (xz >> 4 & 15);
        }

        int z(int cz) {
            return (cz << 4) + (xz & 15);
        }
    }

    /** @param contenus ceux qui ont été ôtés */
    record Lu(int cx, int cz, java.util.List<Contenu> contenus) {
    }

    private PaquetChunk() {
    }

    /**
     * Lit la liste, et ôte du paquet ce qui a un sort. Le tampon est au début du paquet (après son numéro) et y revient. Une
     * erreur de lecture laisse le paquet tel quel : rien n'est écrit avant que tout soit lu.
     *
     * @param sorts numéro d'un type de bloc à contenu → son sort, null s'il ne bouge pas
     */
    static Lu alleger(Object tampon, IntFunction<Sort> sorts) {
        int debut = ByteBufHelper.readerIndex(tampon), fin = ByteBufHelper.writerIndex(tampon);
        try {
            int cx = ByteBufHelper.readInt(tampon), cz = ByteBufHelper.readInt(tampon);
            for (int n = varInt(tampon); n > 0; n--) {
                varInt(tampon);
                sauter(tampon, varInt(tampon) * 8L);
            }
            sauter(tampon, varInt(tampon));
            int liste = ByteBufHelper.readerIndex(tampon), nombre = varInt(tampon), gardes = 0;
            java.util.List<Contenu> contenus = new java.util.ArrayList<>();
            // morceaux gardés, bout à bout : [début, fin[ dans le tampon
            java.util.List<int[]> morceaux = new java.util.ArrayList<>();
            for (int i = 0; i < nombre; i++) {
                int a = ByteBufHelper.readerIndex(tampon);
                int xz = ByteBufHelper.readByte(tampon) & 0xFF, y = ByteBufHelper.readShort(tampon);
                Sort sort = sorts.apply(varInt(tampon));
                int type = ByteBufHelper.readByte(tampon);
                if (type != 0) {
                    valeur(tampon, type, 0);
                }
                int b = ByteBufHelper.readerIndex(tampon);
                if (sort != null) {
                    contenus.add(new Contenu(xz, y, sort));
                }
                if (sort == null) {
                    gardes++;
                    int[] dernier = morceaux.isEmpty() ? null : morceaux.getLast();
                    if (dernier != null && dernier[1] == a) {
                        dernier[1] = b;
                    } else {
                        morceaux.add(new int[] {a, b});
                    }
                }
            }
            int suite = ByteBufHelper.readerIndex(tampon);
            if (gardes < nombre) {
                morceaux.add(new int[] {suite, fin});
                byte[][] octets = new byte[morceaux.size()][];
                for (int i = 0; i < octets.length; i++) {
                    int[] m = morceaux.get(i);
                    octets[i] = new byte[m[1] - m[0]];
                    ByteBufHelper.readerIndex(tampon, m[0]);
                    ByteBufHelper.readBytes(tampon, octets[i]);
                }
                ByteBufHelper.readerIndex(tampon, debut);
                ByteBufHelper.writerIndex(tampon, liste);
                ByteBufHelper.writeVarInt(tampon, gardes);
                for (byte[] o : octets) {
                    ByteBufHelper.writeBytes(tampon, o);
                }
            }
            return new Lu(cx, cz, contenus);
        } finally {
            ByteBufHelper.readerIndex(tampon, debut);
        }
    }

    private static int varInt(Object t) {
        int v = ByteBufHelper.readVarInt(t);
        if (v < 0) {
            throw new IllegalStateException("longueur négative");
        }
        return v;
    }

    private static void sauter(Object t, long octets) {
        if (octets < 0 || octets > ByteBufHelper.readableBytes(t)) {
            throw new IllegalStateException("paquet plus court que ce qu'il annonce");
        }
        ByteBufHelper.skipBytes(t, (int) octets);
    }

    /** Saute une valeur NBT de ce type. */
    private static void valeur(Object t, int type, int profondeur) {
        if (profondeur > 512) {
            throw new IllegalStateException("contenu trop profond");
        }
        switch (type) {
            case 1 -> sauter(t, 1);
            case 2 -> sauter(t, 2);
            case 3, 5 -> sauter(t, 4);
            case 4, 6 -> sauter(t, 8);
            case 7 -> sauter(t, ByteBufHelper.readInt(t));
            case 8 -> sauter(t, ByteBufHelper.readUnsignedShort(t));
            case 9 -> {
                int de = ByteBufHelper.readByte(t);
                for (int n = ByteBufHelper.readInt(t); n > 0; n--) {
                    valeur(t, de, profondeur + 1);
                }
            }
            case 10 -> {
                for (int de = ByteBufHelper.readByte(t); de != 0; de = ByteBufHelper.readByte(t)) {
                    sauter(t, ByteBufHelper.readUnsignedShort(t));
                    valeur(t, de, profondeur + 1);
                }
            }
            case 11 -> sauter(t, ByteBufHelper.readInt(t) * 4L);
            case 12 -> sauter(t, ByteBufHelper.readInt(t) * 8L);
            default -> throw new IllegalStateException("type de contenu inconnu " + type);
        }
    }
}
