package com.example.learning.document.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.SAXParserFactory;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DocumentParserServiceOoxmlTest {

    @Test
    void saxParserFactoryUsesJdkDefaultRatherThanLegacyPullParser() {
        String factoryClass = SAXParserFactory.newInstance().getClass().getName();
        assertFalse(factoryClass.contains("org.gjt.xpp"),
                "SAXParserFactory must not be hijacked by pull-parser: " + factoryClass);
    }

    @Test
    void parsesRealPptxAndDocxDocumentsCleanly() throws Exception {
        DocumentParserService parser = new DocumentParserService();

        Path pptx = Files.createTempFile("ooxml-test-", ".pptx");
        Path docx = Files.createTempFile("ooxml-test-", ".docx");
        try {
            try (XMLSlideShow show = new XMLSlideShow(); OutputStream out = Files.newOutputStream(pptx)) {
                XSLFSlide slide = show.createSlide();
                XSLFTextBox box = slide.createTextBox();
                box.setText("第一章 操作系统概述 进程与线程");
                show.write(out);
            }
            try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(docx)) {
                doc.createParagraph().createRun().setText("操作系统内存管理分页与分段");
                doc.write(out);
            }

            String pptxText = parser.parseDocument(pptx.toString());
            String docxText = parser.parseDocument(docx.toString());

            assertTrue(pptxText.contains("第一章 操作系统概述"), "PPTX text should be extracted: " + pptxText);
            assertTrue(docxText.contains("操作系统内存管理分页与分段"), "DOCX text should be extracted: " + docxText);
        } finally {
            Files.deleteIfExists(pptx);
            Files.deleteIfExists(docx);
        }
    }
}
