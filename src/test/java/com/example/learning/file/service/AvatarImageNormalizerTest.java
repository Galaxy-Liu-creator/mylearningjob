package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvatarImageNormalizerTest {

    private final AvatarImageNormalizer normalizer = new AvatarImageNormalizer();

    @Test
    void scalesLargeJpegDownTo512MaxDimension() throws Exception {
        BufferedImage large = new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = large.createGraphics();
        g.setColor(new Color(40, 120, 90));
        g.fillRect(0, 0, 1600, 1200);
        g.setColor(Color.WHITE);
        g.fillOval(300, 200, 1000, 800);
        g.dispose();

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        ImageIO.write(large, "jpg", raw);
        byte[] sourceBytes = raw.toByteArray();

        AvatarImageNormalizer.NormalizedAvatar result = normalizer.normalize(sourceBytes, "image/jpeg", "portrait.jpeg");
        assertEquals("image/jpeg", result.mediaType());
        assertEquals("portrait.jpg", result.originalName());

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result.bytes()));
        assertEquals(512, decoded.getWidth());
        assertEquals(384, decoded.getHeight());
    }

    @Test
    void preservesPngWhenImageHasTransparencyAndConvertsOpaqueLargePngToJpeg() throws Exception {
        BufferedImage transparent = new BufferedImage(1000, 800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g1 = transparent.createGraphics();
        g1.setColor(new Color(0, 0, 0, 0));
        g1.fillRect(0, 0, 1000, 800);
        g1.setColor(new Color(20, 140, 100, 255));
        g1.fillOval(100, 100, 600, 600);
        g1.dispose();

        ByteArrayOutputStream pngTransparent = new ByteArrayOutputStream();
        ImageIO.write(transparent, "png", pngTransparent);

        AvatarImageNormalizer.NormalizedAvatar alphaResult = normalizer.normalize(
                pngTransparent.toByteArray(), "image/png", "badge.png");
        assertEquals("image/png", alphaResult.mediaType());
        BufferedImage alphaDecoded = ImageIO.read(new ByteArrayInputStream(alphaResult.bytes()));
        assertEquals(512, alphaDecoded.getWidth());
        assertEquals(410, alphaDecoded.getHeight());
        assertTrue(alphaDecoded.getColorModel().hasAlpha());

        BufferedImage opaque = new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = opaque.createGraphics();
        g2.setColor(new Color(30, 80, 120, 255));
        g2.fillRect(0, 0, 1000, 1000);
        g2.dispose();
        ByteArrayOutputStream pngOpaque = new ByteArrayOutputStream();
        ImageIO.write(opaque, "png", pngOpaque);

        AvatarImageNormalizer.NormalizedAvatar opaqueResult = normalizer.normalize(
                pngOpaque.toByteArray(), "image/png", "photo.png");
        assertEquals("image/jpeg", opaqueResult.mediaType());
        BufferedImage opaqueDecoded = ImageIO.read(new ByteArrayInputStream(opaqueResult.bytes()));
        assertEquals(512, opaqueDecoded.getWidth());
        assertEquals(512, opaqueDecoded.getHeight());
    }

    @Test
    void keepsCompactSmallAvatarUnchangedAndRejectsCorruptedBytes() throws Exception {
        BufferedImage small = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        ImageIO.write(small, "jpg", raw);
        byte[] smallBytes = raw.toByteArray();

        AvatarImageNormalizer.NormalizedAvatar result = normalizer.normalize(smallBytes, "image/jpeg", "small.jpg");
        assertSame(smallBytes, result.bytes());

        // Oversized (>256KB) corrupted JPEG header fails explicitly rather than degrading silently
        byte[] corrupted = new byte[300 * 1024];
        corrupted[0] = (byte) 0xFF;
        corrupted[1] = (byte) 0xD8;
        BusinessException ex = assertThrows(BusinessException.class,
                () -> normalizer.normalize(corrupted, "image/jpeg", "broken.jpg"));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
    }
}
