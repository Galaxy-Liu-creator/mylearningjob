package com.example.learning.user.service;

import org.springframework.stereotype.Component;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;

/** Self-contained, headless PNG generation; the answer remains on the server. */
@Component
public class SliderImageGenerator {
    public static final int WIDTH = 320, HEIGHT = 144, PIECE = 48;
    private final SecureRandom random = new SecureRandom();

    public Puzzle generate() {
        int x = 72 + random.nextInt(WIDTH - PIECE - 88);
        int y = 16 + random.nextInt(HEIGHT - PIECE - 32);
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(48 + random.nextInt(80), 132, 144),
                WIDTH, HEIGHT, new Color(178, 200, 140 + random.nextInt(70))));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        for (int i = 0; i < 70; i++) {
            g.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256), 90));
            int size = 12 + random.nextInt(60);
            g.fillOval(random.nextInt(WIDTH), random.nextInt(HEIGHT), size, size);
        }
        Area shape = new Area(new Rectangle(x + 4, y + 10, 34, 34));
        shape.add(new Area(new Ellipse2D.Double(x + 15, y + 2, 14, 16)));
        shape.add(new Area(new Ellipse2D.Double(x + 30, y + 20, 16, 14)));
        shape.subtract(new Area(new Ellipse2D.Double(x - 3, y + 20, 16, 14)));
        var piece = new BufferedImage(PIECE, PIECE, BufferedImage.TYPE_INT_ARGB);
        var pg = piece.createGraphics();
        pg.translate(-x, -y);
        pg.setClip(shape);
        pg.drawImage(image, 0, 0, null);
        pg.setClip(null);
        pg.setColor(Color.WHITE);
        pg.setStroke(new BasicStroke(1.5f));
        pg.draw(shape);
        pg.dispose();
        g.setColor(new Color(12, 35, 31, 180));
        g.fill(shape);
        g.setColor(new Color(255, 255, 255, 200));
        g.draw(shape);
        g.dispose();
        return new Puzzle(x, y, png(image), png(piece));
    }

    private String png(BufferedImage image) {
        try (var out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", out)) throw new IllegalStateException("PNG encoder unavailable");
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) { throw new IllegalStateException("Cannot generate verification image", e); }
    }

    public record Puzzle(int x, int y, String background, String piece) { }
}
