package run.halo.links.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LinkCommentNotificationResourceTest {

    @Test
    void shouldDeclareReasonTypeAndSafeDefaultTemplate() throws IOException {
        String yaml = resource("/extensions/link-comment-notification.yaml");

        assertThat(yaml)
            .contains("kind: ReasonType")
            .contains("name: plugin-links-new-comment-on-link")
            .contains("halo.run/hidden: \"true\"")
            .contains("name: linkTitle")
            .contains("name: linkUrl")
            .contains("name: commentUrl")
            .contains("name: commenter")
            .contains("name: content")
            .contains("name: rawContent")
            .contains("name: commentName")
            .contains("kind: NotificationTemplate")
            .contains("reasonType: plugin-links-new-comment-on-link")
            .contains("language: default")
            .contains("title: \"[(${commenter})] 在「[(${linkTitle})]」页面留下了新评论\"")
            .contains("查看评论：[(${commentUrl})]")
            .contains("th:text=\"${commenter}\"")
            .contains("th:text=\"|「${linkTitle}」|\"")
            .contains("th:href=\"${linkUrl}\"")
            .contains("th:href=\"${commentUrl}\"")
            .contains("th:utext=\"${content}\"")
            .contains("[(${rawContent})]")
            .doesNotContain("ui-permissions")
            .doesNotContain("${email}");
    }

    @Test
    void shouldExposeCommentNotificationControlsInPluginSettings() throws IOException {
        String yaml = resource("/extensions/settings.yaml");
        int commentStart = yaml.indexOf("- group: comment");
        int verificationStart = yaml.indexOf("- group: verification");
        assertThat(commentStart).isGreaterThanOrEqualTo(0);
        assertThat(verificationStart).isGreaterThan(commentStart);
        String commentSettings = yaml.substring(commentStart, verificationStart);

        assertThat(commentSettings)
            .contains("- group: comment")
            .contains("label: 评论通知")
            .contains("name: enabled")
            .contains("id: comment_notification_enabled")
            .contains("name: recipients")
            .contains("label: 通知对象")
            .contains("multiple: true")
            .contains("validation: required")
            .contains("仅所选用户会收到通知")
            .contains("Halo 邮件通知器")
            .doesNotContain("个人通知偏好");
    }

    private String resource(String path) throws IOException {
        try (var input = getClass().getResourceAsStream(path)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
