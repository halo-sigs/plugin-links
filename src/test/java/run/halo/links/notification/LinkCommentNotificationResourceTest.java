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
            .contains("rbac.authorization.halo.run/ui-permissions: |")
            .contains("[\"plugin:links:manage\"]")
            .doesNotContain("halo.run/hidden")
            .doesNotContain("不在用户中心显示")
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
            .contains("label: 接收通知的管理员")
            .contains("multiple: true")
            .contains("validation: required")
            .contains("拥有链接管理权限的管理员")
            .contains("插件不会自动校验权限")
            .contains("Halo 中配置并启用邮件通知器")
            .contains("用户在个人通知偏好中关闭此类型");
    }

    private String resource(String path) throws IOException {
        try (var input = getClass().getResourceAsStream(path)) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
