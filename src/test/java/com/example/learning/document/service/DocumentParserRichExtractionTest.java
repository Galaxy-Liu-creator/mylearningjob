package com.example.learning.document.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.sl.usermodel.PictureData;
import org.apache.poi.util.Units;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DocumentParserRichExtractionTest {

    private final DocumentParserService parser = new DocumentParserService();

    private static byte[] noisyPng(int w, int h, int seed) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        // 使用伪随机像素网格避免纯色 PNG 压缩后字节数过小，真实模拟讲义插图体积
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                int v = (x * 31 + y * 17 + seed * 97) & 0xFFFFFF;
                g.setColor(new Color(v));
                g.fillRect(x, y, 2, 2);
            }
        }
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void pptx_extractsPagesTablesAndImportantFiguresWhileFilteringIconsAndWatermarks(@TempDir Path tempDir) throws Exception {
        Path pptx = tempDir.resolve("os-lecture.pptx");
        byte[] diagramBytes = noisyPng(480, 320, 1);
        byte[] tinyIconBytes = noisyPng(40, 40, 2);
        byte[] watermarkBytes = noisyPng(240, 140, 3);

        try (XMLSlideShow ppt = new XMLSlideShow()) {
            var watermarkData = ppt.addPicture(watermarkBytes, PictureData.PictureType.PNG);
            var diagramData = ppt.addPicture(diagramBytes, PictureData.PictureType.PNG);
            var tinyIconData = ppt.addPicture(tinyIconBytes, PictureData.PictureType.PNG);

            for (int i = 1; i <= 5; i++) {
                XSLFSlide slide = ppt.createSlide();
                slide.createTextBox().setText("第" + i + "页核心内容：操作系统进程管理");
                // 每页都重复出现的页脚水印图（>=3页应被剔除）
                slide.createPicture(watermarkData);
                if (i == 2) {
                    slide.createPicture(diagramData);
                    slide.createPicture(tinyIconData);
                    XSLFTable table = slide.createTable();
                    XSLFTableRow row = table.addRow();
                    row.addCell().setText("状态");
                    row.addCell().setText("含义");
                }
            }
            try (FileOutputStream fos = new FileOutputStream(pptx.toFile())) {
                ppt.write(fos);
            }
        }

        ParsedDocument parsed = parser.parseRichDocument(
                pptx.toString(),
                "application/vnd.openxmlformats-officedocument.presentationml.presentation");

        assertTrue(parsed.structuredText().contains("=== 第 2 页 ==="));
        assertTrue(parsed.structuredText().contains("| 状态 | 含义 |"));
        assertTrue(parsed.structuredText().contains("[文档图片 IMG_1 | 第2页 | 480x320]"));
        assertEquals(1, parsed.images().size());
        ParsedDocument.ExtractedImage fig = parsed.images().get(0);
        assertEquals("IMG_1", fig.assetKey());
        assertEquals(2, fig.pageNo());
        assertEquals(480, fig.width());
        assertEquals(320, fig.height());
        assertEquals("image/png", fig.contentType());
    }

    @Test
    void pdf_extractsPageMarkersAndEmbeddedDiagram(@TempDir Path tempDir) throws Exception {
        Path pdf = tempDir.resolve("network.pdf");
        byte[] diagramBytes = noisyPng(400, 240, 7);
        BufferedImage bi = ImageIO.read(new ByteArrayInputStream(diagramBytes));

        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            PDPage p2 = new PDPage();
            doc.addPage(p2);
            PDImageXObject pdImage = LosslessFactory.createFromImage(doc, bi);
            try (PDPageContentStream cs = new PDPageContentStream(doc, p2)) {
                cs.drawImage(pdImage, 50, 400, 300, 180);
            }
            doc.save(pdf.toFile());
        }

        ParsedDocument parsed = parser.parseRichDocument(pdf.toString(), "application/pdf");

        assertEquals(1, parsed.images().size());
        assertEquals(2, parsed.images().get(0).pageNo());
        assertEquals(400, parsed.images().get(0).width());
        assertTrue(parsed.structuredText().contains("=== 第 2 页 ==="));
        assertTrue(parsed.structuredText().contains("[文档图片 IMG_1 | 第2页 | 400x240]"));
    }

    @Test
    void docx_extractsInlineDiagramNextToParagraph(@TempDir Path tempDir) throws Exception {
        Path docx = tempDir.resolve("guide.docx");
        byte[] diagramBytes = noisyPng(360, 220, 9);

        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            XWPFRun run = p.createRun();
            run.setText("虚拟内存页表转换示意图说明");
            run.addPicture(new ByteArrayInputStream(diagramBytes), Document.PICTURE_TYPE_PNG,
                    "fig.png", Units.toEMU(240), Units.toEMU(150));
            try (FileOutputStream fos = new FileOutputStream(docx.toFile())) {
                doc.write(fos);
            }
        }

        ParsedDocument parsed = parser.parseRichDocument(
                docx.toString(),
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

        assertEquals(1, parsed.images().size());
        assertTrue(parsed.structuredText().contains("虚拟内存页表转换示意图说明"));
        assertTrue(parsed.structuredText().contains("[文档图片 IMG_1 | 360x220]"));
    }
}
