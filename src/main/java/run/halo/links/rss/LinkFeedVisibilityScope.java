package run.halo.links.rss;

/**
 * Visibility scope applied when listing feed items.
 */
public enum LinkFeedVisibilityScope {

    /**
     * Do not apply link visibility filtering.
     */
    ALL,

    /**
     * Only list items whose source link exists and is not deleted.
     */
    ACTIVE_ONLY,

    /**
     * Only list items whose source link exists, is not deleted, and is public.
     */
    PUBLIC_ONLY
}
