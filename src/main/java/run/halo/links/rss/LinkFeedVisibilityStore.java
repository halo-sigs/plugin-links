package run.halo.links.rss;

import java.util.Map;

/**
 * Stores the effective privacy of links used by public feed queries.
 */
public interface LinkFeedVisibilityStore {

    void upsertLinkVisibility(String linkName, boolean isPrivate);

    void upsertLinkVisibilities(Map<String, Boolean> visibilities);

    void deleteLinkVisibility(String linkName);
}
