package org.example.notificationservice;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificationController {
    private final CreditNotifications notifications;

    NotificationController(CreditNotifications notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/notifications")
    List<CreditNotifications.Notification> mine(@AuthenticationPrincipal Jwt jwt) {
        return notifications.forClient(jwt.getSubject());
    }
}
