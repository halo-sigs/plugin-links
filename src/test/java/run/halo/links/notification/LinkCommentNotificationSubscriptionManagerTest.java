package run.halo.links.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.expression.MapAccessor;
import org.springframework.data.domain.Sort;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.core.extension.User;
import run.halo.app.core.extension.notification.Subscription;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.notification.NotificationCenter;
import run.halo.app.notification.UserIdentity;
import run.halo.links.dto.LinkCommentNotificationSettings;
import run.halo.links.endpoint.LinkCommentNotificationSettingsFetcher;
import run.halo.links.service.LinkApplicationCreationCoordinator;

@ExtendWith(MockitoExtension.class)
class LinkCommentNotificationSubscriptionManagerTest {

    @Mock
    ReactiveExtensionClient client;

    @Mock
    NotificationCenter notificationCenter;

    @Mock
    LinkCommentNotificationSettingsFetcher settingsFetcher;

    LinkCommentNotificationSubscriptionManager manager;

    @BeforeEach
    void setUp() {
        var synchronizer = new ManagedNotificationSubscriptionSynchronizer(client,
            notificationCenter, new LinkApplicationCreationCoordinator());
        manager = new LinkCommentNotificationSubscriptionManager(settingsFetcher, synchronizer);
    }

    @Test
    void shouldReconcileAddedRemovedAndDuplicateSubscriptions() {
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true,
            List.of("admin", "reviewer"))));
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(
                subscription("admin"),
                subscription("admin"),
                subscription("removed")
            ));
        givenUser("admin", true);
        givenUser("reviewer", true);
        when(notificationCenter.unsubscribe(any(), any())).thenReturn(Mono.empty());
        when(notificationCenter.subscribe(any(), any()))
            .thenAnswer(invocation -> Mono.just(subscription(
                invocation.<Subscription.Subscriber>getArgument(0).getName())));

        StepVerifier.create(manager.reconcile())
            .expectNext(true)
            .verifyComplete();

        var removedSubscriber = ArgumentCaptor.forClass(Subscription.Subscriber.class);
        verify(notificationCenter).unsubscribe(removedSubscriber.capture(), any());
        assertThat(removedSubscriber.getValue().getName()).isEqualTo("removed");
        var addedSubscribers = ArgumentCaptor.forClass(Subscription.Subscriber.class);
        var reasons = ArgumentCaptor.forClass(Subscription.InterestReason.class);
        verify(notificationCenter, times(2))
            .subscribe(addedSubscribers.capture(), reasons.capture());
        assertThat(addedSubscribers.getAllValues())
            .extracting(Subscription.Subscriber::getName)
            .containsExactlyInAnyOrder("admin", "reviewer");
        assertThat(reasons.getAllValues()).allSatisfy(reason -> {
            assertThat(reason.getReasonType())
                .isEqualTo("plugin-links-new-comment-on-link");
            assertThat(reason.getSubject()).isNull();
            assertThat(reason.getExpression()).startsWith("author != '");
        });
        assertThat(reasons.getAllValues())
            .extracting(Subscription.InterestReason::getExpression)
            .containsExactly("author != 'admin'", "author != 'reviewer'");
    }

    @Test
    void shouldSkipMissingUsersAndRemoveTheirStaleSubscription() {
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true,
            List.of("missing", "reviewer"))));
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(subscription("missing")));
        givenUser("missing", false);
        givenUser("reviewer", true);
        when(notificationCenter.unsubscribe(any(), any())).thenReturn(Mono.empty());
        when(notificationCenter.subscribe(any(), any()))
            .thenReturn(Mono.just(subscription("reviewer")));

        StepVerifier.create(manager.reconcile())
            .expectNext(true)
            .verifyComplete();

        var removed = ArgumentCaptor.forClass(Subscription.Subscriber.class);
        verify(notificationCenter).unsubscribe(removed.capture(), any());
        assertThat(removed.getValue().getName()).isEqualTo("missing");
        var added = ArgumentCaptor.forClass(Subscription.Subscriber.class);
        verify(notificationCenter).subscribe(added.capture(), any());
        assertThat(added.getValue().getName()).isEqualTo("reviewer");
    }

    @Test
    void shouldCleanSubscriptionsWhenDisabledAndRemainIdempotentWhenAligned() {
        when(settingsFetcher.fetch()).thenReturn(
            Mono.just(settings(false, List.of("admin"))),
            Mono.just(settings(true, List.of("admin")))
        );
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(subscription("admin")));
        givenUser("admin", true);
        when(notificationCenter.unsubscribe(any(), any())).thenReturn(Mono.empty());

        StepVerifier.create(manager.reconcile())
            .expectNext(false)
            .verifyComplete();
        StepVerifier.create(manager.reconcile())
            .expectNext(true)
            .verifyComplete();

        verify(notificationCenter, times(1)).unsubscribe(any(), any());
        verify(notificationCenter, never()).subscribe(any(), any());
    }

    @Test
    void shouldReplaceDisabledOrDuplicateSubscriptions() {
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true, List.of("admin"))));
        var disabled = subscription("admin");
        disabled.getSpec().setDisabled(true);
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(disabled));
        givenUser("admin", true);
        when(notificationCenter.subscribe(any(), any()))
            .thenReturn(Mono.just(subscription("admin")));

        StepVerifier.create(manager.reconcile())
            .expectNext(true)
            .verifyComplete();

        verify(notificationCenter).subscribe(any(), any());
        verify(notificationCenter, never()).unsubscribe(any(), any());
    }

    @Test
    void shouldSerializeConcurrentReconciliation() {
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true, List.of("admin"))));
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.empty());
        givenUser("admin", true);
        var active = new AtomicInteger();
        var maximumActive = new AtomicInteger();
        when(notificationCenter.subscribe(any(), any())).thenAnswer(ignored -> Mono.defer(() -> {
            int current = active.incrementAndGet();
            maximumActive.accumulateAndGet(current, Math::max);
            return Mono.delay(Duration.ofMillis(25))
                .then(Mono.fromCallable(() -> {
                    active.decrementAndGet();
                    return subscription("admin");
                }));
        }));

        StepVerifier.create(Flux.merge(manager.reconcile(), manager.reconcile()).collectList())
            .assertNext(results -> assertThat(results).containsExactlyInAnyOrder(true, true))
            .verifyComplete();

        assertThat(maximumActive).hasValue(1);
    }

    @Test
    void shouldCleanupOnlySubscriptionsManagedForThisPlugin() {
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(
                subscription("admin"),
                subscription("other-reason", "other-reason", "author != 'other-reason'"),
                subscription("foreign-expression",
                    LinkCommentNotificationSubscriptionManager.REASON_TYPE,
                    "props.foreign == true")
            ));
        when(notificationCenter.unsubscribe(any(), any())).thenReturn(Mono.empty());

        StepVerifier.create(manager.cleanup()).verifyComplete();

        var subscriber = ArgumentCaptor.forClass(Subscription.Subscriber.class);
        verify(notificationCenter, times(1)).unsubscribe(subscriber.capture(), any());
        assertThat(subscriber.getValue().getName()).isEqualTo("admin");
        verify(client, never()).delete(any());
    }

    @Test
    void shouldExcludeEachRecipientOnlyFromTheirOwnComments() {
        var aliceExpression = LinkCommentNotificationSubscriptionManager
            .interestReason("alice").getExpression();
        var bobExpression = LinkCommentNotificationSubscriptionManager
            .interestReason("bob").getExpression();

        assertThat(evaluate(aliceExpression, "alice")).isFalse();
        assertThat(evaluate(aliceExpression, "bob")).isTrue();
        assertThat(evaluate(bobExpression, "alice")).isTrue();
        assertThat(evaluate(bobExpression, "bob")).isFalse();
    }

    @Test
    void shouldEscapeUsernameInAuthorExpression() {
        var expression = LinkCommentNotificationSubscriptionManager
            .interestReason("o'reilly").getExpression();

        assertThat(evaluate(expression, "o'reilly")).isFalse();
        assertThat(evaluate(expression, "alice")).isTrue();
    }

    @Test
    void shouldExcludeRecipientEmailWhenCommenterUsesAnonymousIdentity() {
        var admin = user("admin");
        admin.getSpec().setEmail("admin@example.test");
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true, List.of("admin"))));
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.empty());
        when(client.fetch(User.class, "admin")).thenReturn(Mono.just(admin));
        when(notificationCenter.subscribe(any(), any()))
            .thenReturn(Mono.just(subscription("admin")));

        StepVerifier.create(manager.reconcile()).expectNext(true).verifyComplete();

        var reason = ArgumentCaptor.forClass(Subscription.InterestReason.class);
        verify(notificationCenter).subscribe(any(), reason.capture());
        var expression = reason.getValue().getExpression();
        assertThat(evaluate(expression, UserIdentity.anonymousWithEmail(
            "admin@example.test").name()))
            .isFalse();
        assertThat(evaluate(expression, "admin")).isFalse();
        assertThat(evaluate(expression, "reviewer")).isTrue();
    }

    @Test
    void shouldReplaceLegacySubjectSubscriptions() {
        var legacy = new Subscription();
        legacy.setMetadata(new Metadata());
        var spec = new Subscription.Spec();
        var subscriber = new Subscription.Subscriber();
        subscriber.setName("admin");
        spec.setSubscriber(subscriber);
        var reason = new Subscription.InterestReason();
        reason.setReasonType(LinkCommentNotificationSubscriptionManager.REASON_TYPE);
        reason.setSubject(Subscription.ReasonSubject.builder()
            .apiVersion("plugin.halo.run/v1alpha1")
            .kind("Plugin")
            .name("PluginLinks")
            .build());
        spec.setReason(reason);
        legacy.setSpec(spec);
        when(settingsFetcher.fetch()).thenReturn(Mono.just(settings(true, List.of("admin"))));
        when(client.listAll(eq(Subscription.class), any(ListOptions.class), any(Sort.class)))
            .thenReturn(Flux.just(legacy));
        givenUser("admin", true);
        when(notificationCenter.unsubscribe(any(), any())).thenReturn(Mono.empty());
        when(notificationCenter.subscribe(any(), any()))
            .thenReturn(Mono.just(subscription("admin")));

        StepVerifier.create(manager.reconcile()).expectNext(true).verifyComplete();

        verify(notificationCenter).unsubscribe(any(), any());
        verify(notificationCenter).subscribe(any(), any());
    }

    @SuppressWarnings("removal")
    private static Boolean evaluate(String expression, String author) {
        var context = SimpleEvaluationContext.forPropertyAccessors(new MapAccessor()).build();
        return new SpelExpressionParser().parseExpression(expression)
            .getValue(context, Map.of("author", author), Boolean.class);
    }

    private void givenUser(String username, boolean exists) {
        when(client.fetch(User.class, username))
            .thenReturn(exists ? Mono.just(user(username)) : Mono.empty());
    }

    private static LinkCommentNotificationSettings settings(boolean notificationEnabled,
        List<String> recipients) {
        var settings = new LinkCommentNotificationSettings();
        settings.setEnabled(notificationEnabled);
        settings.setRecipients(recipients);
        return settings.normalized();
    }

    private static User user(String username) {
        var user = new User();
        var metadata = new Metadata();
        metadata.setName(username);
        user.setMetadata(metadata);
        return user;
    }

    private static Subscription subscription(String username) {
        return subscription(username,
            LinkCommentNotificationSubscriptionManager.REASON_TYPE,
            LinkCommentNotificationSubscriptionManager.interestReason(username).getExpression());
    }

    private static Subscription subscription(String username, String reasonType,
        String expression) {
        var subscription = new Subscription();
        subscription.setMetadata(new Metadata());
        var spec = new Subscription.Spec();
        var subscriber = new Subscription.Subscriber();
        subscriber.setName(username);
        spec.setSubscriber(subscriber);
        var reason = new Subscription.InterestReason();
        reason.setReasonType(reasonType);
        reason.setExpression(expression);
        Subscription.InterestReason.ensureSubjectHasValue(reason);
        spec.setReason(reason);
        subscription.setSpec(spec);
        return subscription;
    }
}
