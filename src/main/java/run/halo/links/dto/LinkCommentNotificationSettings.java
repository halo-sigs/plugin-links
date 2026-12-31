package run.halo.links.dto;

import java.util.LinkedHashSet;
import java.util.List;
import lombok.Data;

@Data
public class LinkCommentNotificationSettings {

    private Boolean enabled;

    private List<String> recipients;

    public static LinkCommentNotificationSettings defaults() {
        var settings = new LinkCommentNotificationSettings();
        settings.setEnabled(false);
        settings.setRecipients(List.of());
        return settings;
    }

    public LinkCommentNotificationSettings normalized() {
        var settings = new LinkCommentNotificationSettings();
        settings.setEnabled(Boolean.TRUE.equals(enabled));
        settings.setRecipients(normalizeRecipients(recipients));
        return settings;
    }

    public boolean notificationEnabled() {
        return Boolean.TRUE.equals(enabled) && !notificationRecipients().isEmpty();
    }

    public List<String> notificationRecipients() {
        return recipients == null ? List.of() : recipients;
    }

    private static List<String> normalizeRecipients(List<String> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return List.of();
        }
        var normalized = new LinkedHashSet<String>();
        for (var recipient : recipients) {
            if (recipient == null) {
                continue;
            }
            var username = recipient.trim();
            if (!username.isEmpty()) {
                normalized.add(username);
            }
        }
        return List.copyOf(normalized);
    }
}
