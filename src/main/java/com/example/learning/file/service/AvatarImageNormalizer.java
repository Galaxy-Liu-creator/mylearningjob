package com.example.learning.file.service;

import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * 头像高清缩放与体积优化器：
 * 在魔数校验与 ClamAV 病毒扫描通过后执行，支持用户直接上传最高 10MB 原图，
 * 并将超大 JPEG/PNG 等比缩放为最大边 512px 的视网膜级头像（约 30-90 KB），
 * 同时在解码前校验像素总量防止解压炸弹导致内存溢出。
 */
@Component
public class AvatarImageNormalizer {

    private static final Logger log = LoggerFactory.getLogger(AvatarImageNormalizer.class);
    static final int MAX_DIMENSION = 512;
    static final int REENCODE_SIZE_THRESHOLD_BYTES = 256 * 1024;
    static final long MAX_SOURCE_PIXELS = 64_000_000L; // 64 MP guard against decompression bombs
    private static final float JPEG_QUALITY = 0.88f;

    public record NormalizedAvatar(byte[] bytes, String mediaType, String originalName) {
    }

    public NormalizedAvatar normalize(byte[] sourceBytes, String mediaType, String originalName) {
        if (sourceBytes == null || sourceBytes.length == 0) {
            return new NormalizedAvatar(sourceBytes, mediaType, originalName);
        }
        // 仅处理静态 JPEG / PNG；保留动态 GIF 与 JDK 未内置解码器的 WebP 原样通过
        if (!"image/jpeg".equals(mediaType) && !"image/png".equals(mediaType)) {
            return new NormalizedAvatar(sourceBytes, mediaType, originalName);
        }

        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(sourceBytes))) {
            if (iis == null) {
                return new NormalizedAvatar(sourceBytes, mediaType, originalName);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return new NormalizedAvatar(sourceBytes, mediaType, originalName);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int srcWidth = reader.getWidth(0);
                int srcHeight = reader.getHeight(0);
                if (srcWidth <= 0 || srcHeight <= 0) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "无法识别图片尺寸，请更换有效图片");
                }
                if ((long) srcWidth * srcHeight > MAX_SOURCE_PIXELS) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "图片像素分辨率过高，请缩小尺寸后重试");
                }

                boolean oversizedDimension = Math.max(srcWidth, srcHeight) > MAX_DIMENSION;
                boolean oversizedBytes = sourceBytes.length > REENCODE_SIZE_THRESHOLD_BYTES;
                if (!oversizedDimension && !oversizedBytes) {
                    return new NormalizedAvatar(sourceBytes, mediaType, originalName);
                }

                BufferedImage source = reader.read(0);
                if (source == null) {
                    return new NormalizedAvatar(sourceBytes, mediaType, originalName);
                }

                double scale = oversizedDimension
                        ? (double) MAX_DIMENSION / Math.max(srcWidth, srcHeight)
                        : 1.0;
                int targetWidth = Math.max(1, (int) Math.round(srcWidth * scale));
                int targetHeight = Math.max(1, (int) Math.round(srcHeight * scale));

                boolean hasTransparency = "image/png".equals(mediaType) && hasActualTransparency(source);
                int canvasType = hasTransparency ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
                BufferedImage scaled = new BufferedImage(targetWidth, targetHeight, canvasType);
                Graphics2D g2d = scaled.createGraphics();
                try {
                    g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2d.drawImage(source, 0, 0, targetWidth, targetHeight, null);
                } finally {
                    g2d.dispose();
                }

                byte[] encoded = hasTransparency ? encodePng(scaled) : encodeJpeg(scaled);
                String targetMediaType = hasTransparency ? "image/png" : "image/jpeg";
                String targetName = replaceExtension(originalName, hasTransparency ? ".png" : ".jpg");

                if (encoded.length == 0 || (!oversizedDimension && encoded.length >= sourceBytes.length)) {
                    return new NormalizedAvatar(sourceBytes, mediaType, originalName);
                }

                log.info("头像自动优化完成: {}x{} ({} bytes) -> {}x{} ({} bytes, {})",
                        srcWidth, srcHeight, sourceBytes.length, targetWidth, targetHeight, encoded.length, targetMediaType);
                return new NormalizedAvatar(encoded, targetMediaType, targetName);
            } finally {
                reader.dispose();
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片内容损坏或无法解码，请更换标准 JPG/PNG/WebP 图片");
        }
    }

    private static boolean hasActualTransparency(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return false;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((image.getRGB(x, y) >>> 24) < 0xFF) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] encodePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "png", baos);
        return baos.toByteArray();
    }

    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(image, "jpg", baos);
            return baos.toByteArray();
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }

    private static String replaceExtension(String originalName, String ext) {
        if (originalName == null || originalName.isBlank()) {
            return "avatar" + ext;
        }
        int dot = originalName.lastIndexOf('.');
        String base = dot > 0 ? originalName.substring(0, dot) : originalName;
        return base + ext;
    }
}
