package run.halo.links.notification;

import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import run.halo.app.core.extension.User;
import run.halo.app.core.extension.notification.Subscription;

/**
 * Describes how one notification type recognizes and computes its subscriptions.
 */
record ManagedSubscriptionPolicy(
    String reasonType,
    Predicate<Subscription> managed,
    Function<User, Subscription.InterestReason> interestReasonFactory,
    BiPredicate<Subscription, Subscription.InterestReason> desiredMatcher
) {
}
