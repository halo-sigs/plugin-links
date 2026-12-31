package run.halo.links.notification;

import static run.halo.app.extension.index.query.Queries.equal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.User;
import run.halo.app.core.extension.notification.Subscription;
import run.halo.app.extension.ExtensionUtil;
import run.halo.app.extension.ListOptions;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.notification.NotificationCenter;
import run.halo.links.service.LinkApplicationCreationCoordinator;

/**
 * Synchronizes the subscriptions owned by one plugin notification type with its configured
 * recipients.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ManagedNotificationSubscriptionSynchronizer {

    private final ReactiveExtensionClient client;

    private final NotificationCenter notificationCenter;

    private final LinkApplicationCreationCoordinator coordinator;

    Mono<Void> reconcile(String coordinationKey, ManagedSubscriptionPolicy policy,
        List<String> recipients) {
        return coordinator.coordinate(coordinationKey,
            () -> reconcileRecipients(policy, recipients));
    }

    private Mono<Void> reconcileRecipients(ManagedSubscriptionPolicy policy,
        List<String> recipients) {
        var current = listManagedSubscriptions(policy);
        var desired = resolveExistingUsers(policy, recipients);
        return Mono.zip(current, desired)
            .flatMap(existingAndDesired -> applyDiff(policy,
                existingAndDesired.getT1(), existingAndDesired.getT2()));
    }

    private Mono<List<Subscription>> listManagedSubscriptions(ManagedSubscriptionPolicy policy) {
        var options = ListOptions.builder()
            .andQuery(equal("spec.reason.reasonType", policy.reasonType()))
            .build();
        return client.listAll(Subscription.class, options, Sort.unsorted())
            .filter(Predicate.not(ExtensionUtil::isDeleted))
            .filter(policy.managed())
            .collectList();
    }

    private Mono<LinkedHashMap<String, Subscription.InterestReason>> resolveExistingUsers(
        ManagedSubscriptionPolicy policy, List<String> recipients) {
        return Flux.fromIterable(recipients)
            .concatMap(username -> client.fetch(User.class, username)
                .filter(Predicate.not(ExtensionUtil::isDeleted))
                .map(user -> new RecipientInterest(username,
                    policy.interestReasonFactory().apply(user)))
                .switchIfEmpty(Mono.defer(() -> {
                    log.warn("[plugin-links] Notification recipient user [{}] no longer exists",
                        username);
                    return Mono.empty();
                })))
            .collect(LinkedHashMap::new, (recipientsByUser, recipient) ->
                recipientsByUser.put(recipient.username(), recipient.interestReason()));
    }

    private Mono<Void> applyDiff(ManagedSubscriptionPolicy policy, List<Subscription> existing,
        LinkedHashMap<String, Subscription.InterestReason> desiredRecipients) {
        var subscriptionsByUser = new LinkedHashMap<String, List<Subscription>>();
        for (var subscription : existing) {
            String username = subscription.getSpec().getSubscriber().getName();
            subscriptionsByUser.computeIfAbsent(username, ignored -> new ArrayList<>())
                .add(subscription);
        }

        var removals = existing.stream()
            .filter(subscription -> {
                String username = subscription.getSpec().getSubscriber().getName();
                var desired = desiredRecipients.get(username);
                return desired == null
                    || !policy.desiredMatcher().test(subscription, desired);
            })
            .toList();
        var additions = desiredRecipients.entrySet().stream()
            .filter(entry -> !hasOneEnabledSubscription(
                subscriptionsByUser.get(entry.getKey()),
                entry.getKey(),
                entry.getValue(),
                policy))
            .toList();

        return Flux.concat(
                Flux.fromIterable(removals).concatMap(this::unsubscribe),
                Flux.fromIterable(additions).concatMap(entry ->
                    subscribe(entry.getKey(), entry.getValue()))
            )
            .then();
    }

    private Mono<Void> unsubscribe(Subscription subscription) {
        var storedReason = subscription.getSpec().getReason();
        var reason = new Subscription.InterestReason();
        reason.setReasonType(storedReason.getReasonType());
        reason.setExpression(storedReason.getExpression());
        reason.setSubject(storedReason.getSubject());
        return notificationCenter.unsubscribe(
            subscriber(subscription.getSpec().getSubscriber().getName()), reason);
    }

    private Mono<Subscription> subscribe(String username,
        Subscription.InterestReason interestReason) {
        return notificationCenter.subscribe(subscriber(username), interestReason);
    }

    private static boolean hasOneEnabledSubscription(List<Subscription> subscriptions,
        String username, Subscription.InterestReason desired,
        ManagedSubscriptionPolicy policy) {
        return subscriptions != null
            && subscriptions.size() == 1
            && !subscriptions.getFirst().getSpec().isDisabled()
            && username.equals(subscriptions.getFirst().getSpec().getSubscriber().getName())
            && policy.desiredMatcher().test(subscriptions.getFirst(), desired);
    }

    private static Subscription.Subscriber subscriber(String username) {
        var subscriber = new Subscription.Subscriber();
        subscriber.setName(username);
        return subscriber;
    }

    private record RecipientInterest(String username,
                                     Subscription.InterestReason interestReason) {
    }
}
