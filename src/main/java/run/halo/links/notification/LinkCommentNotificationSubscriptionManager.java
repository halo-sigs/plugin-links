package run.halo.links.notification;

import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.Plugin;
import run.halo.app.core.extension.User;
import run.halo.app.core.extension.notification.Subscription;
import run.halo.app.extension.GroupVersionKind;
import run.halo.app.notification.UserIdentity;
import run.halo.links.endpoint.LinkCommentNotificationSettingsFetcher;

@Component
@RequiredArgsConstructor
public class LinkCommentNotificationSubscriptionManager {

    static final String REASON_TYPE = "plugin-links-new-comment-on-link";

    private static final String COORDINATION_KEY =
        LinkCommentNotificationSubscriptionManager.class.getName();

    private static final GroupVersionKind PLUGIN_GVK =
        GroupVersionKind.fromExtension(Plugin.class);

    private static final ManagedSubscriptionPolicy POLICY = new ManagedSubscriptionPolicy(
        REASON_TYPE,
        LinkCommentNotificationSubscriptionManager::isManaged,
        user -> interestReason(user.getMetadata().getName(), emailOf(user)),
        LinkCommentNotificationSubscriptionManager::matchesDesired
    );

    private final LinkCommentNotificationSettingsFetcher settingsFetcher;

    private final ManagedNotificationSubscriptionSynchronizer synchronizer;

    public Mono<Boolean> reconcile() {
        return Mono.defer(() -> settingsFetcher.fetch()
            .flatMap(settings -> {
                boolean enabled = settings.notificationEnabled();
                var recipients = enabled
                    ? settings.notificationRecipients() : List.<String>of();
                return synchronizer.reconcile(COORDINATION_KEY, POLICY, recipients)
                    .thenReturn(enabled);
            }));
    }

    public Mono<Void> cleanup() {
        return synchronizer.reconcile(COORDINATION_KEY, POLICY, List.of());
    }

    private static boolean isManaged(Subscription subscription) {
        if (subscription == null || subscription.getSpec() == null
            || subscription.getSpec().getSubscriber() == null
            || StringUtils.isBlank(subscription.getSpec().getSubscriber().getName())) {
            return false;
        }
        var reason = subscription.getSpec().getReason();
        if (reason == null || !Objects.equals(REASON_TYPE, reason.getReasonType())) {
            return false;
        }
        if (StringUtils.isNotBlank(reason.getExpression())) {
            return reason.getExpression().startsWith(expressionFor(
                subscription.getSpec().getSubscriber().getName(), null))
                && Subscription.InterestReason.isFallbackSubject(reason.getSubject());
        }
        var subject = reason.getSubject();
        return subject != null
            && Objects.equals(PLUGIN_GVK.groupVersion().toString(), subject.getApiVersion())
            && Objects.equals(PLUGIN_GVK.kind(), subject.getKind())
            && StringUtils.isNotBlank(subject.getName());
    }

    static Subscription.InterestReason interestReason(String username) {
        return interestReason(username, null);
    }

    static Subscription.InterestReason interestReason(String username, String email) {
        return interestReasonFromExpression(expressionFor(username, email));
    }

    /**
     * Halo only evaluates an interest expression when the subject is its fallback value, so
     * recipient subscriptions use an author predicate instead of a concrete plugin subject.
     */
    private static Subscription.InterestReason interestReasonFromExpression(String expression) {
        var reason = new Subscription.InterestReason();
        reason.setReasonType(REASON_TYPE);
        reason.setExpression(expression);
        return reason;
    }

    private static boolean matchesDesired(Subscription subscription,
        Subscription.InterestReason desired) {
        var stored = subscription.getSpec().getReason();
        return Objects.equals(stored.getExpression(), desired.getExpression())
            && Subscription.InterestReason.isFallbackSubject(stored.getSubject());
    }

    private static String expressionFor(String username, String email) {
        var expression = "author != '" + escapeSpelLiteral(username) + "'";
        if (StringUtils.isNotBlank(email)) {
            var anonymousIdentity = UserIdentity.anonymousWithEmail(email).name();
            expression += " and author != '" + escapeSpelLiteral(anonymousIdentity) + "'";
        }
        return expression;
    }

    private static String emailOf(User user) {
        return user.getSpec() == null ? null : user.getSpec().getEmail();
    }

    private static String escapeSpelLiteral(String value) {
        return value.replace("\\", "\\\\").replace("'", "''");
    }
}
