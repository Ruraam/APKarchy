package dev.ruraam.apkarchy;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.assertEquals;

public final class DebaiFnvTest {
    @Test
    public void matchesPinnedDebaiFnvVariantForHello() {
        assertEquals(0x005a0d15131ec7a1L,
                DebaiFnv.hash("hello".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    public void emptyBufferUsesPinnedOffsetBasis() {
        assertEquals(DebaiFnv.OFFSET_BASIS, DebaiFnv.hash(new byte[0]));
    }

    @Test
    public void preservesUnsignedByteSemantics() {
        assertEquals(DebaiFnv.update(DebaiFnv.OFFSET_BASIS, (byte) 0xff),
                DebaiFnv.update(DebaiFnv.OFFSET_BASIS, (byte) -1));
    }
}
