package run.halo.links.notification;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.Plugin;
import run.halo.app.core.extension.content.Comment;
import run.halo.app.core.extension.notification.Reason;
import run.halo.app.extension.GroupVersionKind;
import run.halo.app.extension.Ref;
import run.halo.app.infra.ExternalLinkProcessor;
import run.halo.app.notification.NotificationReasonEmitter;
import run.halo.app.notification.UserIdentity;
import run.halo.app.plugin.PluginContext;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.links.route.LinkBaseSettings;

@Component
@RequiredArgsConstructor
public class LinkCommentNotificationPublisher {

    static final String LINKS_ROUTE_PATH = "/links";

    private static final String BASE_SETTING_GROUP = "base";

    private static final GroupVersionKind PLUGIN_GVK =
        GroupVersionKind.fromExtension(Plugin.class);

    private final LinkCommentNotificationSubscriptionManager subscriptionManager;

    private final NotificationReasonEmitter reasonEmitter;

    private final ExternalLinkProcessor externalLinkProcessor;

    private final ReactiveSettingFetcher settingFetcher;

    private final PluginContext pluginContext;

    public Mono<Void> publish(Comment comment) {
        if (!isLinkPageComment(comment)) {
            return Mono.empty();
        }
        return subscriptionManager.reconcile()
            .flatMap(enabled -> {
                if (!enabled) {
                    return Mono.empty();
                }
                return getLinkTitle()
                    .flatMap(title -> emit(comment, title));
            });
    }

    boolean isLinkPageComment(Comment comment) {
        if (comment == null || comment.getSpec() == null) {
            return false;
        }
        Ref subjectRef = comment.getSpec().getSubjectRef();
        return subjectRef != null
            && Ref.groupKindEquals(subjectRef, PLUGIN_GVK)
            && StringUtils.equals(pluginContext.getName(), subjectRef.getName());
    }

    private Mono<String> getLinkTitle() {
        return settingFetcher.fetch(BASE_SETTING_GROUP, LinkBaseSettings.class)
            .defaultIfEmpty(LinkBaseSettings.defaults())
            .map(LinkBaseSettings::normalizedTitle)
            .onErrorReturn(LinkBaseSettings.DEFAULT_TITLE);
    }

    private Mono<Void> emit(Comment comment, String linkTitle) {
        var spec = comment.getSpec();
        var owner = spec.getOwner();
        String commentName = comment.getMetadata() == null
            ? "" : StringUtils.defaultString(comment.getMetadata().getName());
        String linkUrl = externalLinkProcessor.processLink(LINKS_ROUTE_PATH);
        String commentUrl = commentPermalink(linkUrl, commentName);
        String commenter = commenter(owner);
        String originalContent = StringUtils.defaultString(spec.getContent());
        String content = convertRelativeImageLinks(originalContent);
        String rawContent = StringUtils.defaultIfBlank(spec.getRaw(), originalContent);

        var subject = Reason.Subject.builder()
            .apiVersion(PLUGIN_GVK.groupVersion().toString())
            .kind(PLUGIN_GVK.kind())
            .name(pluginContext.getName())
            .title(linkTitle)
            .url(linkUrl)
            .build();
        var attributes = Map.<String, Object>of(
            "linkTitle", linkTitle,
            "linkUrl", linkUrl,
            "commentUrl", commentUrl,
            "commenter", commenter,
            "content", content,
            "rawContent", rawContent,
            "commentName", commentName
        );
        return reasonEmitter.emit(
            LinkCommentNotificationSubscriptionManager.REASON_TYPE,
            builder -> builder
                .author(identityFrom(owner))
                .subject(subject)
                .attributes(attributes)
        );
    }

    private String convertRelativeImageLinks(String content) {
        var document = Jsoup.parse(content);
        document.select("img").forEach(image -> {
            var source = image.attr("src");
            image.attr("src", externalLinkProcessor.processLink(source));
        });
        return document.body().html();
    }

    static String commenter(Comment.CommentOwner owner) {
        if (owner == null) {
            return "匿名用户";
        }
        return StringUtils.defaultIfBlank(
            StringUtils.defaultIfBlank(owner.getDisplayName(), owner.getName()),
            "匿名用户"
        );
    }

    static UserIdentity identityFrom(Comment.CommentOwner owner) {
        if (owner == null || StringUtils.isBlank(owner.getName())) {
            return UserIdentity.of("system");
        }
        if (Comment.CommentOwner.KIND_EMAIL.equals(owner.getKind())) {
            return UserIdentity.anonymousWithEmail(owner.getName());
        }
        return UserIdentity.of(owner.getName());
    }

    static String commentPermalink(String pageUrl, String commentName) {
        if (StringUtils.isAnyBlank(pageUrl, commentName)) {
            return pageUrl;
        }
        try {
            var fragment = "halo-comment="
                + URLEncoder.encode(commentName, StandardCharsets.UTF_8);
            return UriComponentsBuilder.fromUriString(pageUrl)
                .fragment(fragment)
                .build(true)
                .toUriString();
        } catch (IllegalArgumentException error) {
            return pageUrl;
        }
    }
}
