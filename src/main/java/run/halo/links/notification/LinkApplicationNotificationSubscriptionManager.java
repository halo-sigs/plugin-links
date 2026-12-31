package run.halo.links.notification;

import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.notification.Subscription;
import run.halo.app.extension.GroupVersionKind;
import run.halo.links.endpoint.LinkApplicationSettingsFetcher;
import run.halo.links.extension.LinkApplication;

@Component
@RequiredArgsConstructor
public class LinkApplicationNotificationSubscriptionManager {

    static final String REASON_TYPE = "plugin-links-new-link-application";

    private static final String COORDINATION_KEY =
        LinkApplicationNotificationSubscriptionManager.class.getName();

    private static final GroupVersionKind APPLICATION_GVK =
        GroupVersionKind.fromExtension(LinkApplication.class);

    private static final ManagedSubscriptionPolicy POLICY = new ManagedSubscriptionPolicy(
        REASON_TYPE,
        LinkApplicationNotificationSubscriptionManager::isManaged,
        user -> interestReason(),
        LinkApplicationNotificationSubscriptionManager::matchesDesired
    );

    private final LinkApplicationSettingsFetcher settingsFetcher;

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
        if (reason == null || !Objects.equals(REASON_TYPE, reason.getReasonType())
            || StringUtils.isNotBlank(reason.getExpression())) {
            return false;
        }
        var subject = reason.getSubject();
        return subject != null
            && Objects.equals(APPLICATION_GVK.groupVersion().toString(), subject.getApiVersion())
            && Objects.equals(APPLICATION_GVK.kind(), subject.getKind())
            && StringUtils.isBlank(subject.getName());
    }

    static Subscription.InterestReason interestReason() {
        var reason = new Subscription.InterestReason();
        reason.setReasonType(REASON_TYPE);
        reason.setSubject(Subscription.ReasonSubject.builder()
            .apiVersion(APPLICATION_GVK.groupVersion().toString())
            .kind(APPLICATION_GVK.kind())
            .build());
        return reason;
    }

    private static boolean matchesDesired(Subscription subscription,
        Subscription.InterestReason desired) {
        var stored = subscription.getSpec().getReason();
        return Objects.equals(stored.getReasonType(), desired.getReasonType())
            && Objects.equals(stored.getExpression(), desired.getExpression())
            && Objects.equals(stored.getSubject(), desired.getSubject());
    }
}
