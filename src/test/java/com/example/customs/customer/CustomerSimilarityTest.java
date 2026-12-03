package com.example.customs.customer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 去重相似度：阈值 0.86，宁可不合并也不自动合并错。 */
class CustomerSimilarityTest {

    private static double sim(String a, String b) {
        return CustomerService.similarity(CustomerService.normalizeName(a), CustomerService.normalizeName(b));
    }

    @Test
    void sameNameIsIdentical() {
        assertEquals(1.0, sim("Coffee Co Ltd", "coffee co ltd"), 0.0001);
    }

    @Test
    void punctuationAndCaseVariantsAreClose() {
        double s = sim("Coffee Co., Ltd", "COFFEE CO LTD");
        assertTrue(s >= 0.86, "标点/大小写差异应判为同一家，实际 " + s);
    }

    @Test
    void differentCompaniesAreNotSimilar() {
        double s = sim("Coffee Co Ltd", "Ningbo Plastics Machinery");
        assertTrue(s < 0.86, "不该误判，实际 " + s);
    }

    @Test
    void emptyNamesAreSafe() {
        assertEquals(0.0, CustomerService.similarity("", "abc"), 0.0001);
    }
}
