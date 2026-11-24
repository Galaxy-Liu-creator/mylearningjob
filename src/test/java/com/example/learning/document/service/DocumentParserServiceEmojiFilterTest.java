package com.example.learning.document.service;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class DocumentParserServiceEmojiFilterTest {

    @Test
    void rejectsClassicYellowEmojiStickerOnWhiteBackground() {
        BufferedImage emoji = new BufferedImage(360, 320, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = emoji.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 360, 320);
        // Classic round golden-yellow emoji face
        g.setColor(new Color(255, 200, 45));
        g.fillOval(70, 50, 220, 220);
        g.setColor(new Color(80, 50, 15));
        g.fillOval(130, 120, 24, 24);
        g.fillOval(206, 120, 24, 24);
        g.drawArc(135, 165, 90, 50, 190, 160);
        g.dispose();

        DocumentParserService.ImageVisualProfile profile = DocumentParserService.analyzeVisualProfile(emoji);
        assertTrue(DocumentParserService.isLikelyEmojiOrSticker(360, 320, 360.0 / 320.0, profile),
                "应拦截白底高饱和黄色圆形表情包");
    }

    @Test
    void retainsTechnicalDiagramWithBoxesAndArrows() {
        BufferedImage diagram = new BufferedImage(600, 420, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = diagram.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 600, 420);
        g.setColor(new Color(30, 40, 55));
        g.drawRect(40, 60, 160, 90);
        g.drawRect(240, 60, 160, 90);
        g.drawRect(440, 60, 120, 90);
        g.drawLine(200, 105, 240, 105);
        g.drawLine(400, 105, 440, 105);
        g.drawRect(140, 240, 320, 110);
        g.dispose();

        DocumentParserService.ImageVisualProfile profile = DocumentParserService.analyzeVisualProfile(diagram);
        assertFalse(DocumentParserService.isLikelyEmojiOrSticker(600, 420, 600.0 / 420.0, profile),
                "不得误杀黑白/蓝灰结构示意图");
        assertNull(DocumentParserService.computeVisualHint(600, 420, 600.0 / 420.0, profile));
    }

    @Test
    void retainsWideWarmShadedChartDiagram() {
        BufferedImage wideChart = new BufferedImage(468, 282, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = wideChart.createGraphics();
        g.setColor(new Color(245, 210, 90));
        g.fillRect(0, 0, 468, 282);
        g.setColor(Color.BLACK);
        g.drawRect(20, 20, 420, 240);
        g.dispose();

        DocumentParserService.ImageVisualProfile profile = DocumentParserService.analyzeVisualProfile(wideChart);
        assertFalse(DocumentParserService.isLikelyEmojiOrSticker(468, 282, 468.0 / 282.0, profile),
                "宽幅黄底示意图（aspect > 1.45 且非白底边缘）不得被误杀");
    }

    @Test
    void flagsCompactHighSaturationCartoonForPromptWarning() {
        BufferedImage sticker = new BufferedImage(320, 320, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sticker.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 320, 320);
        g.setColor(new Color(235, 65, 145)); // pink/red cartoon icon
        g.fillOval(70, 70, 180, 180);
        g.dispose();

        DocumentParserService.ImageVisualProfile profile = DocumentParserService.analyzeVisualProfile(sticker);
        assertFalse(DocumentParserService.isLikelyEmojiOrSticker(320, 320, 1.0, profile));
        assertNotNull(DocumentParserService.computeVisualHint(320, 320, 1.0, profile));
    }

    @Test
    void detectsDecorativeEmojiShapeNames() {
        assertTrue(DocumentParserService.isDecorativeHintName("emoji_thinking.png"));
        assertTrue(DocumentParserService.isDecorativeHintName("表情包_点赞"));
        assertTrue(DocumentParserService.isDecorativeHintName("meme-cat"));
        assertFalse(DocumentParserService.isDecorativeHintName("Picture 3"));
        assertFalse(DocumentParserService.isDecorativeHintName("进程五态转换图"));
    }
}
