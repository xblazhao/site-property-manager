package com.property.wuye.controller;

import com.property.wuye.service.BusinessService;
import com.property.wuye.util.Json;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HttpPolicyTest {
    @Test
    void sessionsCanBeRevokedAndAttemptWindowsAreSeparate() {
        var manager = new SessionManager();
        var identity = new BusinessService.Identity("id", "version");
        var token = manager.issue(identity);
        assertEquals(identity, manager.identity(token));
        manager.revoke(token);
        assertThrows(SecurityException.class, () -> manager.identity(token));
        manager.limit("a", 1);
        assertThrows(SessionManager.Busy.class, () -> manager.limit("a", 1));
        manager.limit("b", 1);
    }

    @Test
    void rejectsAmbiguousJsonAndQuotesSpreadsheetText() {
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{\"x\":1,\"x\":2}"));
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{}{}"));
        assertEquals("\"' =SUM(A1)\"", ApiController.csv(" =SUM(A1)"));
        assertEquals("\"-18.60\"", ApiController.csv("-18.60"));
    }
}
