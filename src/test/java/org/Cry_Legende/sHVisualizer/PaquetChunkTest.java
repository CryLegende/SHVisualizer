package org.Cry_Legende.sHVisualizer;

import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Un paquet de chunk perd les contenus voulus et rien d'autre ; illisible, il reste intact. */
class PaquetChunkTest {

    private static final IntFunction<PaquetChunk.Sort> SORTS = n -> n == 7 ? PaquetChunk.Sort.DISPARAIT : n == 300 ? PaquetChunk.Sort.SE_VIDE : null;

    private static void varInt(ByteBuf b, int v) {
        while ((v & ~0x7F) != 0) {
            b.writeByte(v & 0x7F | 0x80);
            v >>>= 7;
        }
        b.writeByte(v);
    }

    private static void nom(ByteBuf b, String s) {
        byte[] o = s.getBytes(StandardCharsets.UTF_8);
        b.writeShort(o.length).writeBytes(o);
    }

    private static ByteBuf paquet(int... types) {
        ByteBuf b = Unpooled.buffer();
        b.writeInt(-3).writeInt(12);
        varInt(b, 2);
        for (int i = 0; i < 2; i++) {
            varInt(b, i + 1);
            varInt(b, 37);
            b.writeZero(37 * 8);
        }
        varInt(b, 5000);
        for (int i = 0; i < 5000; i++) {
            b.writeByte(i);
        }
        varInt(b, types.length);
        for (int i = 0; i < types.length; i++) {
            b.writeByte(i << 4 | 15 - i).writeShort(-60 + i);
            varInt(b, types[i]);
            if (i == 0) {
                // sans contenu
                b.writeByte(0);
                continue;
            }
            b.writeByte(10);
            b.writeByte(8);
            nom(b, "CustomName");
            nom(b, "Étagère n° " + i);
            b.writeByte(9);
            nom(b, "liste");
            b.writeByte(10).writeInt(2);
            b.writeByte(3);
            nom(b, "n");
            b.writeInt(4).writeByte(0).writeByte(0);
            b.writeByte(12);
            nom(b, "longs");
            b.writeInt(3).writeLong(1).writeLong(2).writeLong(3);
            b.writeByte(0);
        }
        // la lumière, à la suite
        for (int i = 0; i < 3000; i++) {
            b.writeByte(200 - i);
        }
        return b;
    }

    private static byte[] octets(ByteBuf b) {
        byte[] o = new byte[b.readableBytes()];
        b.getBytes(b.readerIndex(), o);
        return o;
    }

    @org.junit.jupiter.api.BeforeAll
    static void tampons() {
        PacketEnv.install();
    }

    @Test
    void oteSeulementCeQuiAUnSort() {
        ByteBuf b = paquet(7, 2, 300, 2, 7);
        PaquetChunk.Lu lu = PaquetChunk.alleger(b, SORTS);
        assertEquals(-3, lu.cx());
        assertEquals(12, lu.cz());
        assertEquals(List.of(PaquetChunk.Sort.DISPARAIT, PaquetChunk.Sort.SE_VIDE, PaquetChunk.Sort.DISPARAIT), lu.contenus().stream().map(PaquetChunk.Contenu::sort).toList());
        assertEquals(-3 * 16 + 2, lu.contenus().get(1).x(-3));
        assertEquals(12 * 16 + 13, lu.contenus().get(1).z(12));
        assertEquals(-58, lu.contenus().get(1).y());
        assertEquals(0, b.readerIndex());
        // relu : les deux gardés, plus rien à ôter, et la lumière est intacte à la fin
        ByteBuf copie = b.copy();
        assertEquals(0, PaquetChunk.alleger(b, SORTS).contenus().size());
        assertEquals(2, PaquetChunk.alleger(copie, n -> PaquetChunk.Sort.SE_VIDE).contenus().size());
        byte[] fin = octets(b), avant = octets(paquet(7, 2, 300, 2, 7));
        assertArrayEquals(java.util.Arrays.copyOfRange(avant, avant.length - 3000, avant.length), java.util.Arrays.copyOfRange(fin, fin.length - 3000, fin.length));
    }

    @Test
    void sansRienAOterRienNeChange() {
        ByteBuf b = paquet(7, 2, 300);
        byte[] avant = octets(b);
        assertEquals(0, PaquetChunk.alleger(b, n -> null).contenus().size());
        assertArrayEquals(avant, octets(b));
    }

    @Test
    void toutOter() {
        ByteBuf b = paquet(7, 7);
        PaquetChunk.alleger(b, SORTS);
        assertEquals(0, PaquetChunk.alleger(b, n -> PaquetChunk.Sort.SE_VIDE).contenus().size());
    }

    @Test
    void illisibleResteIntact() {
        ByteBuf b = paquet(7, 2, 300);
        b.writerIndex(b.writerIndex() - 3100);
        byte[] avant = octets(b);
        assertThrows(RuntimeException.class, () -> PaquetChunk.alleger(b, SORTS));
        assertArrayEquals(avant, octets(b));
        assertEquals(0, ByteBufHelper.readerIndex(b));
    }

    /** Le nom d'un bloc donne le même type que le jeu. */
    @Test
    void typeDUnBloc() {
        java.util.Map<String, String> attendus = java.util.Map.of("oak_wall_hanging_sign", "hanging_sign", "oak_wall_sign", "sign", "red_wall_banner", "banner",
                "player_wall_head", "skull", "skeleton_skull", "skull", "warped_shelf", "shelf", "chiseled_bookshelf", "chiseled_bookshelf",
                "spawner", "mob_spawner", "suspicious_sand", "brushable_block", "soul_campfire", "campfire");
        attendus.forEach((bloc, type) -> assertEquals(type, Allegement.type(bloc)));
    }
}
