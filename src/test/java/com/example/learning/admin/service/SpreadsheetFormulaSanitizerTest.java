package com.example.learning.admin.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SpreadsheetFormulaSanitizerTest {

    @Test
    void prefixesEveryFormulaMarkerAfterLeadingWhitespace() {
        assertEquals("'=SUM(A1:A2)", SpreadsheetFormulaSanitizer.sanitize("=SUM(A1:A2)"));
        assertEquals("' +1", SpreadsheetFormulaSanitizer.sanitize(" +1"));
        assertEquals("'\t-1", SpreadsheetFormulaSanitizer.sanitize("\t-1"));
        assertEquals("'\n@cmd", SpreadsheetFormulaSanitizer.sanitize("\n@cmd"));
    }

    @Test
    void leavesNormalAndEmptyValuesAlone() {
        assertEquals("普通文本", SpreadsheetFormulaSanitizer.sanitize("普通文本"));
        assertEquals("   ", SpreadsheetFormulaSanitizer.sanitize("   "));
        assertEquals("", SpreadsheetFormulaSanitizer.sanitize(""));
        assertNull(SpreadsheetFormulaSanitizer.sanitize(null));
    }
}
