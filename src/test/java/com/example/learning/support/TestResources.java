package com.example.learning.support;

import com.example.learning.file.entity.StoredFile;

/** HTTP/Service 测试可复用的最小资源夹具。 */
public final class TestResources {

    private TestResources() {
    }

    public static StoredFile privateImportDocument(long id) {
        StoredFile file = new StoredFile();
        file.setId(id);
        file.setOwnerUserId(TestPrincipals.OWNER_ID);
        file.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
        file.setOriginalName("test-document-" + id + ".pdf");
        file.setStorageKey("test-resource-" + id);
        file.setDetectedMediaType("application/pdf");
        file.setSizeBytes(12L);
        file.setSha256("0".repeat(64));
        file.setStatus(StoredFile.Status.SAFE);
        file.setVisibility(StoredFile.Visibility.PRIVATE);
        return file;
    }
}
