package run.halo.links.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import run.halo.app.core.extension.Plugin;
import run.halo.app.core.extension.content.Comment;
import run.halo.app.core.extension.content.Post;
import run.halo.app.core.extension.notification.Reason;
import run.halo.app.extension.GroupVersionKind;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.Ref;
import run.halo.app.infra.ExternalLinkProcessor;
import run.halo.app.notification.NotificationReasonEmitter;
import run.halo.app.notification.ReasonPayload;
import run.halo.app.notification.UserIdentity;
import run.halo.app.plugin.PluginContext;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.links.route.LinkBaseSettings;

@ExtendWith(MockitoExtension.class)
class LinkCommentNotificationPublisherTest {

    @Mock
    LinkCommentNotificationSubscriptionManager subscriptionManager;

    @Mock
    NotificationReasonEmitter reasonEmitter;

    @Mock
    ExternalLinkProcessor externalLinkProcessor;

    @Mock
    ReactiveSettingFetcher settingFetcher;

    @Mock
    PluginContext pluginContext;

    LinkCommentNotificationPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new LinkCommentNotificationPublisher(subscriptionManager, reasonEmitter,
            externalLinkProcessor, settingFetcher, pluginContext);
    }

    @Test
    void shouldIgnoreCommentsThatAreNotForThisLinksPage() {
        when(pluginContext.getName()).thenReturn("PluginLinks");

        StepVerifier.create(publisher.publish(comment(
            ref(GroupVersionKind.fromExtension(Post.class), "post-1"))))
            .verifyComplete();
        StepVerifier.create(publisher.publish(comment(
            ref(GroupVersionKind.fromExtension(Plugin.class), "PluginOther"))))
            .verifyComplete();

        verifyNoInteractions(subscriptionManager, reasonEmitter, externalLinkProcessor,
            settingFetcher);
    }

    @Test
    void shouldReconcileBeforeEmittingTheCommentReason() {
        var reconciliation = Sinks.<Boolean>one();
        when(pluginContext.getName()).thenReturn("PluginLinks");
        when(subscriptionManager.reconcile()).thenReturn(reconciliation.asMono());
        when(settingFetcher.fetch("base", LinkBaseSettings.class))
            .thenReturn(Mono.just(baseSettings("友情链接")));
        when(externalLinkProcessor.processLink("/links"))
            .thenReturn("https://example.test/links");
        when(reasonEmitter.emit(any(), any())).thenReturn(Mono.empty());
        var comment = comment(ref(GroupVersionKind.fromExtension(Plugin.class), "PluginLinks"));

        StepVerifier.create(publisher.publish(comment))
            .then(() -> verify(reasonEmitter, never()).emit(any(), any()))
            .then(() -> reconciliation.tryEmitValue(true))
            .verifyComplete();

        var payload = capturePayload();
        assertThat(payload.getAuthor())
            .isEqualTo(UserIdentity.anonymousWithEmail("guest@example.test"));
        assertThat(payload.getSubject())
            .extracting(Reason.Subject::getApiVersion, Reason.Subject::getKind,
                Reason.Subject::getName, Reason.Subject::getTitle, Reason.Subject::getUrl)
            .containsExactly("plugin.halo.run/v1alpha1", "Plugin", "PluginLinks",
                "友情链接", "https://example.test/links");
        assertThat(payload.getAttributes())
            .containsExactlyInAnyOrderEntriesOf(Map.of(
                "linkTitle", "友情链接",
                "linkUrl", "https://example.test/links",
                "commentUrl", "https://example.test/links#halo-comment=comment-1",
                "commenter", "访客",
                "content", "<p>这是一条评论</p>",
                "rawContent", "这是一条评论",
                "commentName", "comment-1"
            ));
    }

    @Test
    void shouldNotEmitWhenCommentNotificationsAreDisabled() {
        when(pluginContext.getName()).thenReturn("PluginLinks");
        when(subscriptionManager.reconcile()).thenReturn(Mono.just(false));

        StepVerifier.create(publisher.publish(comment(
            ref(GroupVersionKind.fromExtension(Plugin.class), "PluginLinks"))))
            .verifyComplete();

        verifyNoInteractions(reasonEmitter, externalLinkProcessor, settingFetcher);
    }

    @Test
    void shouldFallbackToDefaultPageTitleAndUserDisplayName() {
        when(pluginContext.getName()).thenReturn("PluginLinks");
        when(subscriptionManager.reconcile()).thenReturn(Mono.just(true));
        when(settingFetcher.fetch("base", LinkBaseSettings.class))
            .thenReturn(Mono.error(new IllegalStateException("settings unavailable")));
        when(externalLinkProcessor.processLink("/links"))
            .thenReturn("https://example.test/links");
        when(reasonEmitter.emit(any(), any())).thenReturn(Mono.empty());
        var owner = new Comment.CommentOwner();
        owner.setKind("User");
        owner.setName("alice");
        owner.setDisplayName(" ");
        var comment = comment(ref(GroupVersionKind.fromExtension(Plugin.class), "PluginLinks"),
            owner);

        StepVerifier.create(publisher.publish(comment)).verifyComplete();

        var payload = capturePayload();
        assertThat(payload.getAuthor()).isEqualTo(UserIdentity.of("alice"));
        assertThat(payload.getAttributes())
            .containsEntry("linkTitle", "链接")
            .containsEntry("commenter", "alice");
    }

    @Test
    void shouldPropagateReconciliationFailureToCaller() {
        when(pluginContext.getName()).thenReturn("PluginLinks");
        when(subscriptionManager.reconcile())
            .thenReturn(Mono.error(new IllegalStateException("failed")));

        StepVerifier.create(publisher.publish(comment(
            ref(GroupVersionKind.fromExtension(Plugin.class), "PluginLinks"))))
            .expectErrorMessage("failed")
            .verify();

        verifyNoInteractions(reasonEmitter);
    }

    @Test
    void shouldConvertRelativeImageLinksInCommentContent() {
        when(pluginContext.getName()).thenReturn("PluginLinks");
        when(subscriptionManager.reconcile()).thenReturn(Mono.just(true));
        when(settingFetcher.fetch("base", LinkBaseSettings.class))
            .thenReturn(Mono.just(baseSettings("友情链接")));
        when(externalLinkProcessor.processLink("/links"))
            .thenReturn("https://example.test/links");
        when(externalLinkProcessor.processLink("/upload/comment.png"))
            .thenReturn("https://example.test/upload/comment.png");
        when(reasonEmitter.emit(any(), any())).thenReturn(Mono.empty());
        var comment = comment(ref(GroupVersionKind.fromExtension(Plugin.class), "PluginLinks"));
        comment.getSpec().setContent(
            "<p>看图：<img src=\"/upload/comment.png\" alt=\"示意图\"></p>");

        StepVerifier.create(publisher.publish(comment)).verifyComplete();

        var payload = capturePayload();
        assertThat(payload.getAttributes().get("content").toString())
            .contains("src=\"https://example.test/upload/comment.png\"")
            .doesNotContain("src=\"/upload/comment.png\"");
        assertThat(payload.getAttributes()).containsEntry("rawContent", "这是一条评论");
    }

    @Test
    void shouldBuildCommentPermalinkAndFallbackForInvalidInput() {
        assertThat(LinkCommentNotificationPublisher.commentPermalink(
            "https://example.test/links", "comment-1"))
            .isEqualTo("https://example.test/links#halo-comment=comment-1");
        assertThat(LinkCommentNotificationPublisher.commentPermalink(
            "https://example.test/links", " "))
            .isEqualTo("https://example.test/links");
        assertThat(LinkCommentNotificationPublisher.commentPermalink(null, "comment-1"))
            .isNull();
    }

    private ReasonPayload capturePayload() {
        @SuppressWarnings("unchecked")
        var consumer = ArgumentCaptor.forClass(Consumer.class);
        verify(reasonEmitter).emit(
            eq(LinkCommentNotificationSubscriptionManager.REASON_TYPE), consumer.capture());
        var builder = ReasonPayload.builder();
        consumer.getValue().accept(builder);
        return builder.build();
    }

    private static LinkBaseSettings baseSettings(String title) {
        var settings = new LinkBaseSettings();
        settings.setTitle(title);
        return settings;
    }

    private static Ref ref(GroupVersionKind gvk, String name) {
        var ref = new Ref();
        ref.setGroup(gvk.group());
        ref.setKind(gvk.kind());
        ref.setName(name);
        return ref;
    }

    private static Comment comment(Ref subjectRef) {
        return comment(subjectRef, emailOwner());
    }

    private static Comment comment(Ref subjectRef, Comment.CommentOwner owner) {
        var comment = new Comment();
        var metadata = new Metadata();
        metadata.setName("comment-1");
        comment.setMetadata(metadata);
        var spec = new Comment.CommentSpec();
        spec.setSubjectRef(subjectRef);
        spec.setOwner(owner);
        spec.setContent("<p>这是一条评论</p>");
        spec.setRaw("这是一条评论");
        comment.setSpec(spec);
        return comment;
    }

    private static Comment.CommentOwner emailOwner() {
        var owner = new Comment.CommentOwner();
        owner.setKind(Comment.CommentOwner.KIND_EMAIL);
        owner.setName("guest@example.test");
        owner.setDisplayName("访客");
        return owner;
    }
}
