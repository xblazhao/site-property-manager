package com.ruoyi.web.controller.wuye;

import com.ruoyi.framework.web.service.SessionStore;
import com.ruoyi.framework.web.service.LoginChallengeService;
import com.ruoyi.wuye.util.Json;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HttpPolicyTest {
    @Test
    void sessionsCanBeRevokedAndAttemptWindowsAreSeparate() {
        var manager = new LoginChallengeService();
        var sessions = new SessionStore.Local();
        var identity = new SessionStore.Ticket("id", "version", System.currentTimeMillis() + 60_000);
        sessions.put("test", identity);
        assertEquals(identity, sessions.touch("test"));
        sessions.delete("test");
        assertNull(sessions.touch("test"));
        manager.limit("a", 1);
        assertThrows(LoginChallengeService.Busy.class, () -> manager.limit("a", 1));
        manager.limit("b", 1);
    }

    @Test
    void rejectsAmbiguousJsonAndQuotesSpreadsheetText() {
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{\"x\":1,\"x\":2}"));
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("{}{}"));
        assertEquals("\"' =SUM(A1)\"", RecordController.csv(" =SUM(A1)"));
        assertEquals("\"-18.60\"", RecordController.csv("-18.60"));
    }
}
