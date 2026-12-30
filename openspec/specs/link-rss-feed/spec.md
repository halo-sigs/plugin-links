# link-rss-feed Specification

## Purpose
Define RSS/Atom tracking for friend links, including link-level configuration, lightweight status, embedded feed item storage, refresh flows, retention, and Console reading workflows.
## Requirements
### Requirement: Link RSS configuration
The system SHALL allow each `Link` to optionally configure RSS/Atom tracking through `spec.rss` with
a Link-level enable switch and a list of feed URLs, and SHALL start initial refresh from the
backend when an approved LinkApplication creates an enabled subscription.

#### Scenario: RSS is disabled by default
- **WHEN** an existing link has no `spec.rss` value
- **THEN** the system treats RSS tracking as disabled for that link

#### Scenario: User enables RSS tracking with feed URLs
- **WHEN** a user saves a link with `spec.rss.enabled` set to `true` and
  `spec.rss.feedUrls` containing one or more absolute HTTP or HTTPS URLs
- **THEN** the system persists the RSS configuration on the `Link` resource
- **AND** the system does not persist `spec.rss.feedUrl`

#### Scenario: Enabled RSS requires at least one feed URL
- **WHEN** a user saves a link with `spec.rss.enabled` set to `true` and
  `spec.rss.feedUrls` absent, empty, or containing only blank values
- **THEN** the system rejects the RSS configuration without enabling RSS tracking

#### Scenario: User enables RSS tracking for the first time
- **WHEN** a user creates a link with RSS tracking enabled or enables RSS tracking on an existing
  link
- **THEN** the Console starts an initial RSS refresh after saving the link
- **AND** the Console does not wait for the initial RSS refresh to complete before completing the
  save modal flow

#### Scenario: Application approval creates an enabled subscription
- **WHEN** backend LinkApplication approval creates a Link with RSS tracking enabled
- **THEN** the backend starts an initial RSS refresh for that Link
- **AND** Console does not need to trigger refresh from its approval-success callback

#### Scenario: Initial RSS refresh failure does not block saved link
- **WHEN** the initial RSS refresh started after a successful Link save or application approval fails
- **THEN** the saved `Link` remains persisted with its RSS configuration
- **AND** the LinkApplication remains `APPROVED` when the Link came from approval
- **AND** the Console does not reopen or keep open the save modal because of the initial RSS refresh
  failure

#### Scenario: User disables RSS tracking
- **WHEN** a user sets `spec.rss.enabled` to `false`
- **THEN** the system excludes that link from scheduled RSS refreshes

#### Scenario: Feed URLs do not create feed-level subscriptions
- **WHEN** a link has multiple values in `spec.rss.feedUrls`
- **THEN** the system treats the link as one RSS subscription
- **AND** the system does not require per-feed enablement, names, groups, or sidebar identities

### Requirement: Link RSS status
The system SHALL store lightweight aggregate RSS runtime state and per-feed
runtime state on `Link.status.rss`.

#### Scenario: Feed fetch succeeds
- **WHEN** the system successfully refreshes one configured feed URL for a link
- **THEN** it updates the matching per-feed status with the feed URL, latest
  success time, conditional request metadata, latest published item time, and
  item count
- **AND** it updates aggregate `status.rss` state for the owning link, including
  latest fetch time, latest success time, latest published item time, and total
  cached item count

#### Scenario: Feed fetch fails
- **WHEN** the system fails to refresh one configured feed URL for a link
- **THEN** it records the failure message and failure count on that feed URL's
  per-feed status
- **AND** it does not overwrite successful status for the link's other feed URLs

#### Scenario: Removed feed URL status is not retained
- **WHEN** a feed URL is removed from `spec.rss.feedUrls`
- **THEN** subsequent RSS status updates do not retain runtime status for that
  removed feed URL

#### Scenario: Feed item content is not stored in status
- **WHEN** the system updates `status.rss`
- **THEN** it does not store feed item arrays, raw feed XML, article HTML, or article summaries in the `Link` resource

### Requirement: RSS conditional validators expire
The system SHALL periodically force a full RSS/Atom fetch for each configured
feed URL instead of trusting conditional request validators forever.

#### Scenario: Fresh validators are sent with cached items
- **WHEN** an enabled link feed URL has cached items
- **AND** its per-feed RSS status contains `ETag` or `Last-Modified` validators
- **AND** the validators have freshness metadata newer than the validator freshness window
- **THEN** the refresh request includes the usable conditional request headers

#### Scenario: Empty local cache skips validators
- **WHEN** an enabled link feed URL has no cached items
- **AND** its per-feed RSS status contains `ETag` or `Last-Modified` validators
- **THEN** the refresh request does not include `If-None-Match` or `If-Modified-Since`

#### Scenario: Missing freshness metadata skips validators
- **WHEN** an enabled link feed URL has cached items
- **AND** its per-feed RSS status contains `ETag` or `Last-Modified` validators
- **AND** the validators do not have freshness metadata
- **THEN** the refresh request does not include `If-None-Match` or `If-Modified-Since`

#### Scenario: Stale validators are not sent
- **WHEN** an enabled link feed URL has cached items
- **AND** its per-feed RSS status contains `ETag` or `Last-Modified` validators
- **AND** the validators are older than the validator freshness window
- **THEN** the refresh request does not include `If-None-Match` or `If-Modified-Since`

#### Scenario: Real feed response refreshes validator freshness
- **WHEN** a feed URL refresh receives a successful response with a feed body
- **AND** the response contains `ETag` or `Last-Modified` validators
- **THEN** the system stores those validators on the per-feed RSS status
- **AND** the system records the validator freshness time for that feed URL

#### Scenario: Not-modified response preserves validator freshness
- **WHEN** a feed URL refresh receives `304 Not Modified`
- **THEN** the system preserves the previous per-feed validators
- **AND** the system preserves the previous validator freshness time

#### Scenario: Failed refresh preserves validator freshness
- **WHEN** a feed URL refresh fails
- **THEN** the system preserves the previous per-feed validators
- **AND** the system preserves the previous validator freshness time

#### Scenario: Invalid Last-Modified is not sent
- **WHEN** an enabled link feed URL has cached items
- **AND** its stored `Last-Modified` validator contains an invalid 2038 timestamp
- **THEN** the refresh request does not include `If-Modified-Since`

### Requirement: Embedded feed item store
The system SHALL store RSS/Atom feed items in a plugin-local SQLite database instead of Halo
Extension resources.

#### Scenario: Feed item is cached
- **WHEN** the system parses a feed item from an enabled link feed URL
- **THEN** it stores the item in SQLite with link name, feed URL, stable item ID, item URL, title,
  summary, author, published time, updated time, first-seen time, fetched time, and content hash

#### Scenario: Same item is refreshed again from the same feed URL
- **WHEN** a subsequent refresh returns a feed item with the same stable identity from the same
  link name and feed URL
- **THEN** the system updates the existing cached item instead of inserting a duplicate
- **AND** the system preserves the item's first-seen time while updating refreshed item data

#### Scenario: Same source-local identity appears in another feed URL
- **WHEN** two configured feed URLs under the same link return feed items with the same
  source-local stable identity
- **THEN** the system does not let one feed URL overwrite the other feed URL's cached item

#### Scenario: Large feed cache does not create Extension items
- **WHEN** the cached feed item count reaches 100000 records
- **THEN** the system still stores those records outside Halo Extension storage

### Requirement: Legacy Nitrite feed item migration
The system SHALL perform a one-time migration from a legacy Nitrite feed item database before
using SQLite as the active feed item store.

#### Scenario: Readable legacy database is migrated
- **WHEN** the plugin starts with a legacy Nitrite database and without a completed migration
  marker
- **THEN** the system copies every readable feed item into a temporary SQLite database
- **AND** it preserves the item identity, link name, feed URL, URL, title, summary, author,
  published time, updated time, first-seen time, fetched time, content hash, read state, favorite
  state, and read-later state

#### Scenario: Migration is validated before cutover
- **WHEN** all readable legacy records have been processed
- **THEN** the system validates the temporary SQLite schema version, migrated record counts, and
  SQLite consistency
- **AND** it atomically promotes the temporary database only after validation succeeds

#### Scenario: Individual legacy record is unreadable
- **WHEN** the migration cannot decode one legacy feed item record
- **THEN** the system records a structured error for that record when identifying information is
  available
- **AND** it continues migrating the remaining readable records
- **AND** the skipped record does not cause a persistent Console warning

#### Scenario: Legacy database is entirely unreadable
- **WHEN** the migration cannot open or enumerate the legacy Nitrite database
- **THEN** the system attempts recognized Nitrite JSON backups from newest to oldest
- **AND** it migrates the first backup that can be imported and read
- **AND** it isolates the unreadable live legacy database when a backup succeeds

#### Scenario: No legacy source is readable
- **WHEN** neither the live legacy Nitrite database nor any recognized Nitrite JSON backup can be
  imported and read
- **THEN** the system isolates the unreadable live legacy database when it exists
- **AND** it initializes an empty SQLite feed item database
- **AND** it completes the storage cutover without blocking link management

#### Scenario: Migration fails before cutover
- **WHEN** a temporary SQLite write, validation, or promotion fails before migration is marked
  complete
- **THEN** the system leaves the legacy Nitrite database unchanged
- **AND** it does not expose the temporary database as the active store
- **AND** it retries a full migration on the next plugin start

### Requirement: Legacy migration completion boundary
The system SHALL persist a migration completion marker independently of the active SQLite file so
that legacy data is never imported again after a completed cutover.

#### Scenario: Completed migration is not repeated
- **WHEN** the plugin starts after migration has been marked complete
- **THEN** the system does not open or import the legacy Nitrite database
- **AND** the result is unchanged when the active SQLite file is absent or manually replaced

#### Scenario: Cutover is interrupted before the external marker is written
- **WHEN** an atomically promoted SQLite database records internally that migration completed but
  the external completion marker is absent
- **THEN** the system recreates the external marker
- **AND** it does not repeat the migration

#### Scenario: Legacy source is retained after migration
- **WHEN** migration completes successfully
- **THEN** the system keeps the original legacy Nitrite database unchanged as a read-only
  migration-time snapshot
- **AND** normal RSS operations never write to that legacy database

### Requirement: SQLite feed item durability mode
The system SHALL configure the active SQLite feed item database for transactional, serialized
access with write-ahead logging, full synchronous durability, and a bounded busy timeout.

#### Scenario: Active database connection is opened
- **WHEN** the plugin opens the SQLite feed item database
- **THEN** the connection uses `journal_mode=WAL`, `synchronous=FULL`, and `busy_timeout=5000`

#### Scenario: Feed item write succeeds
- **WHEN** an RSS operation performs one or more related feed item writes
- **THEN** the system commits those writes in an explicit SQLite transaction
- **AND** concurrent feed item operations do not use the shared connection simultaneously

#### Scenario: Feed item write fails
- **WHEN** a feed item transaction fails before commit
- **THEN** the system rolls back the transaction without exposing a partial update

#### Scenario: Plugin storage lifecycle ends
- **WHEN** the last SQLite database component owned by the plugin is destroyed
- **THEN** the system closes its connection
- **AND** it deregisters SQLite JDBC drivers loaded by the retiring plugin classloader
- **AND** a later plugin database lifecycle can register the driver and open SQLite again

### Requirement: SQLite storage lifecycle
The system SHALL open the active SQLite database directly at startup and leave database backup and
repair to the user. It SHALL NOT create SQLite snapshots, run a startup-wide consistency scan, or
automatically restore, quarantine, rotate, or replace existing SQLite database files.

#### Scenario: Active database opens successfully
- **WHEN** the plugin starts with an existing SQLite feed item database
- **THEN** it opens the database and applies compatible schema initialization
- **AND** it does not run a full database consistency check during normal startup

#### Scenario: Active database cannot be opened
- **WHEN** opening the active database or initializing its schema fails
- **THEN** RSS storage remains unavailable for that plugin run and the failure is logged
- **AND** the system leaves the existing database files in place for manual repair or restore
- **AND** it does not restore old snapshots or replace the database with an empty cache
- **AND** link and link-group management remain available

#### Scenario: Existing SQLite file takes precedence over legacy data
- **WHEN** an active SQLite file exists but the external migration marker is absent
- **THEN** the system attempts to open that SQLite database without importing legacy Nitrite data
- **AND** it records migration completion only after opening and schema initialization succeed
- **AND** an unreadable SQLite file is not overwritten with legacy data

#### Scenario: Active database is absent after completed migration
- **WHEN** the active SQLite file is absent and migration has been marked complete
- **THEN** the system initializes an empty SQLite feed item database
- **AND** it does not restore old snapshots or repeat legacy Nitrite migration

#### Scenario: Old backup and recovery files exist
- **WHEN** snapshots, quarantined databases, or backup and restore temporary files from an older
  plugin version remain in the storage directory
- **THEN** the system leaves those files unchanged for the user to manage

#### Scenario: User repairs or restores the database
- **WHEN** the user repairs or restores the SQLite database while the plugin is stopped
- **THEN** the next plugin startup attempts to open that database normally

### Requirement: Runtime RSS storage failure isolation
The system SHALL isolate persistent SQLite runtime failures to RSS functionality and leave file
repair or restoration to the user.

#### Scenario: Persistent runtime storage failure occurs
- **WHEN** bounded handling of a transient SQLite error does not restore normal database access
- **THEN** the system stops scheduled RSS refresh and feed item reads and writes for the current
  plugin run
- **AND** it does not replace the open database files while the plugin is running

#### Scenario: Console accesses unavailable RSS storage
- **WHEN** RSS storage is unavailable for the current plugin run
- **THEN** Console RSS feed item operations return an explicit service-unavailable error
- **AND** link and link-group management operations remain available

#### Scenario: Theme accesses unavailable RSS storage
- **WHEN** a theme-facing RSS lookup occurs while RSS storage is unavailable
- **THEN** the lookup returns no cached feed items without failing theme rendering

#### Scenario: Link deletion needs unavailable RSS storage
- **WHEN** a Link enters deletion while RSS storage is unavailable
- **THEN** the system does not finalize deletion until its cached feed items can be removed

### Requirement: Feed item saved states
The system SHALL store site-level favorite and read-later states for cached RSS/Atom feed
items in the embedded feed item store.

#### Scenario: New item defaults to unsaved states
- **WHEN** the system caches a feed item that has not been seen before
- **THEN** the item is stored with favorite and read-later states set to false

#### Scenario: Existing saved states survive refresh
- **WHEN** a subsequent refresh returns a feed item with the same stable identity
- **THEN** the system preserves the existing read, favorite, and read-later states while
  updating refreshed item content

#### Scenario: Favorite and read-later can coexist
- **WHEN** the Console marks the same cached feed item as favorite and read-later
- **THEN** the system persists both states as true for that item

### Requirement: Feed discovery
The system SHALL support discovering RSS/Atom feed URLs for a link website URL,
prioritizing Halo default feed paths before HTML link discovery.

#### Scenario: Halo default feed URLs are discovered first
- **WHEN** the user requests feed discovery for a website whose origin exposes a
  valid RSS or Atom document at `/rss.xml` or `/feed/moments/rss.xml`
- **THEN** the system returns the available Halo default feed URLs without
  enabling RSS automatically
- **AND** the system does not fetch or return HTML alternate-link discovery
  results for that request
- **AND** the system does not return a single `feedUrl` field

#### Scenario: Feed links are discovered from HTML after Halo defaults are unavailable
- **WHEN** the user requests feed discovery for a website that does not expose a
  valid RSS or Atom document at `/rss.xml` or `/feed/moments/rss.xml`
- **AND** the website exposes one or more RSS or Atom `<link>` elements
- **THEN** the system returns the discovered feed URLs without enabling RSS
  automatically
- **AND** the system does not return a single `feedUrl` field

#### Scenario: No feed is discovered
- **WHEN** the user requests feed discovery for a website without a valid Halo
  default feed URL or discoverable HTML feed link
- **THEN** the system returns an empty feed URL list and leaves the link RSS
  configuration unchanged

### Requirement: Manual feed refresh
The system SHALL allow users to manually refresh RSS for an enabled link from the Console.

#### Scenario: Manual refresh inserts new items
- **WHEN** a user manually refreshes a link with RSS enabled and one or more
  configured feed URLs
- **THEN** the system fetches each configured feed URL, caches new feed items,
  and updates `status.rss`

#### Scenario: Manual refresh isolates feed URL failures
- **WHEN** a user manually refreshes a link with multiple configured feed URLs
  and one feed URL fails
- **THEN** the system records failure status for the failed feed URL
- **AND** the system still caches and reports successful results from the other
  feed URLs

#### Scenario: Manual refresh rejects disabled link
- **WHEN** a user manually refreshes a link with RSS disabled
- **THEN** the system rejects the refresh request without fetching any feed URL

#### Scenario: Manual refresh rejects enabled link without feed URLs
- **WHEN** a user manually refreshes a link with RSS enabled but no configured
  feed URLs
- **THEN** the system rejects the refresh request without fetching any feed URL

### Requirement: Scheduled feed refresh settings
The system SHALL expose plugin settings that control scheduled RSS refresh behavior while keeping
link-level RSS subscriptions under `Link.spec.rss`.

#### Scenario: Scheduled RSS refresh is enabled by default
- **WHEN** the plugin settings have not been customized
- **THEN** scheduled RSS refresh is enabled

#### Scenario: Configure scheduled RSS refresh interval
- **WHEN** an administrator configures the scheduled RSS refresh interval
- **THEN** the system uses that interval to decide when a scheduled RSS refresh run is due

#### Scenario: Configure scheduled RSS refresh batch size
- **WHEN** an administrator configures the maximum links per scheduled RSS refresh run
- **THEN** one scheduled RSS refresh run processes no more than that number of links

#### Scenario: Disable scheduled RSS refresh globally
- **WHEN** an administrator disables scheduled RSS refresh
- **THEN** the scheduler does not refresh RSS feeds automatically
- **AND** existing link-level RSS settings remain unchanged

### Requirement: Scheduled feed refresh
The system SHALL refresh enabled link feeds on a configurable background schedule when scheduled
RSS refresh is enabled.

#### Scenario: Scheduled refresh processes enabled links
- **WHEN** scheduled RSS refresh is enabled and a scheduled refresh run is due
- **THEN** the system refreshes links whose `spec.rss.enabled` is `true` and
  whose `spec.rss.feedUrls` contains at least one feed URL

#### Scenario: Scheduled refresh processes every configured feed URL
- **WHEN** the scheduled RSS refresh processes an enabled link with multiple
  configured feed URLs
- **THEN** the system attempts to refresh each configured feed URL for that link

#### Scenario: Scheduled refresh skips disabled links
- **WHEN** the scheduled RSS refresh runs
- **THEN** the system does not fetch feeds for links whose `spec.rss.enabled` is absent or `false`

#### Scenario: Scheduled refresh skips links without feed URLs
- **WHEN** the scheduled RSS refresh runs
- **THEN** the system does not fetch feeds for enabled links whose
  `spec.rss.feedUrls` is absent, empty, or only blank

#### Scenario: Scheduled refresh does not run while globally disabled
- **WHEN** scheduled RSS refresh is disabled in plugin settings
- **THEN** the scheduler does not fetch any feed URLs automatically

#### Scenario: Scheduled refresh respects per-run limit
- **WHEN** more eligible RSS-enabled links exist than the configured maximum links per run
- **THEN** the scheduled refresh run processes no more than the configured maximum number of links

#### Scenario: Scheduled refresh prefers stale RSS status
- **WHEN** more eligible RSS-enabled links exist than the configured maximum links per run
- **THEN** the scheduler prioritizes links whose `status.rss.lastFetchedAt` is absent or oldest

### Requirement: Cursor-based feed item listing
The system SHALL expose a Console API for listing cached feed items with cursor pagination.

#### Scenario: First page is listed
- **WHEN** the Console requests recent feed items with a limit
- **THEN** the system returns at most that many items ordered by published time descending and stable ID descending

#### Scenario: Next page is listed
- **WHEN** the Console requests feed items with a cursor containing the previous page boundary
- **THEN** the system returns items older than that cursor without repeating items from the previous page

#### Scenario: Items are filtered by link
- **WHEN** the Console requests feed items for a specific link
- **THEN** the system returns only cached items associated with that link

#### Scenario: Items are filtered by group
- **WHEN** the Console requests feed items for a specific link group
- **THEN** the system returns only cached items for links currently assigned to that group

#### Scenario: Items are filtered by read state
- **WHEN** the Console requests feed items by read or unread state
- **THEN** the system returns only cached items matching that read state

#### Scenario: Item read state is updated
- **WHEN** the Console marks a cached feed item as read or unread
- **THEN** the system persists that read state in the embedded feed item store

### Requirement: Bulk feed item mark-read API
The system SHALL expose a Console API operation that marks visible cached unread RSS/Atom feed items
as read without requiring the Console to provide individual item IDs.

#### Scenario: All unread items are marked read
- **WHEN** the Console submits the bulk mark-read operation without a link scope
- **THEN** the system marks every visible cached feed item whose read state is false as read
- **AND** hidden items keep their existing read state
- **AND** the system returns the number of visible items updated

#### Scenario: Selected link unread items are marked read
- **WHEN** the Console submits the bulk mark-read operation with a link metadata name
- **THEN** the system marks every visible cached feed item for that link whose read state is false as
  read
- **AND** hidden items and cached feed items for other links keep their existing read state
- **AND** the system returns the number of visible items updated

#### Scenario: Already read items are not counted
- **WHEN** the bulk mark-read operation matches visible cached feed items that are already read
- **THEN** those items remain read
- **AND** they are not included in the returned updated count

#### Scenario: Empty bulk mark-read scope is a no-op
- **WHEN** the bulk mark-read operation matches no visible unread cached feed items
- **THEN** the system does not create feed item records
- **AND** the system returns an updated count of 0

### Requirement: Saved feed item listing filters
The system SHALL allow the Console to filter cached RSS/Atom feed items by favorite and
read-later state.

#### Scenario: Items are filtered by favorite state
- **WHEN** the Console requests feed items with a favorite-state filter
- **THEN** the system returns only cached items matching that favorite state

#### Scenario: Items are filtered by read-later state
- **WHEN** the Console requests feed items with a read-later-state filter
- **THEN** the system returns only cached items matching that read-later state

#### Scenario: Saved-state filters combine with existing filters
- **WHEN** the Console requests feed items with link, group, read, favorite, or read-later
  filters
- **THEN** the system applies all provided filters before returning the cursor-paginated page

### Requirement: Saved feed item state updates
The system SHALL allow the Console to update favorite and read-later state for cached
RSS/Atom feed items.

#### Scenario: Item favorite state is updated
- **WHEN** the Console marks a cached feed item as favorite or not favorite
- **THEN** the system persists that favorite state in the embedded feed item store

#### Scenario: Item read-later state is updated
- **WHEN** the Console marks a cached feed item as read-later or not read-later
- **THEN** the system persists that read-later state in the embedded feed item store

#### Scenario: Missing item state update is rejected
- **WHEN** the Console updates favorite or read-later state for an unknown cached feed item ID
- **THEN** the system returns a not-found response without creating a new item

### Requirement: Feed item retention
The system SHALL enforce retention limits for cached RSS/Atom feed items using the last time an
item was returned by its feed for age-based cleanup, and SHALL NOT delete items that are part of
their feed's most recently returned batch during count-based cleanup.

#### Scenario: Per-link item limit is exceeded
- **WHEN** a link has more cached feed items than the configured per-link limit
- **THEN** the system deletes the oldest unsaved cached items for that link that are not part of
  their feed's most recently returned batch until the limit is satisfied or only protected items
  remain

#### Scenario: Global item limit is exceeded
- **WHEN** the embedded feed item store contains more records than the configured global limit
- **THEN** the system deletes the oldest unsaved cached feed items that are not part of their
  feed's most recently returned batch until the limit is satisfied or only protected items remain

#### Scenario: Item is part of the feed's most recently returned batch
- **WHEN** a cached feed item is returned by its feed in the most recent feed batch
- **THEN** count-based retention does not delete that item

#### Scenario: Age limit is exceeded
- **WHEN** an unsaved cached feed item has not been returned by its feed for longer than the
  configured retention age
- **THEN** the system deletes that cached feed item during retention cleanup

#### Scenario: Remote publication time is older than the age limit
- **WHEN** an unsaved cached feed item's remote published time is older than the configured retention age
- **AND** the item was returned by its feed within the configured retention age
- **THEN** age-based retention does not delete that cached feed item

### Requirement: Saved feed item retention protection
The system SHALL protect favorite and read-later feed items from normal RSS/Atom cache
retention cleanup.

#### Scenario: Age limit excludes saved items
- **WHEN** retention cleanup deletes cached feed items older than the configured age limit
- **THEN** it does not delete items whose favorite or read-later state is true

#### Scenario: Per-link limit excludes saved items
- **WHEN** retention cleanup deletes excess cached feed items for a link
- **THEN** it deletes only unsaved items for that link

#### Scenario: Global limit excludes saved items
- **WHEN** retention cleanup deletes excess cached feed items globally
- **THEN** it deletes only unsaved items

### Requirement: Link deletion feed cache cleanup
The system SHALL remove cached RSS/Atom feed items that belong to a `Link` when that `Link` is deleted.

#### Scenario: Deleted link cache is removed
- **WHEN** a `Link` enters deletion and RSS/Atom feed items are cached with that link's metadata name
- **THEN** the system removes those cached feed items before the `Link` deletion is finalized

#### Scenario: Saved items do not survive link deletion
- **WHEN** a deleted `Link` has cached RSS/Atom feed items marked as read, favorite, or read-later
- **THEN** the system removes those cached feed items together with the rest of that link's feed cache

#### Scenario: Link without cached feed items is deleted
- **WHEN** a `Link` enters deletion and no RSS/Atom feed items are cached with that link's metadata name
- **THEN** the system finalizes the `Link` deletion without creating feed item records

#### Scenario: Normal retention still protects saved items
- **WHEN** normal RSS/Atom cache retention cleanup runs for links that are not being deleted
- **THEN** the system continues to protect cached feed items whose favorite or read-later state is true

### Requirement: Console RSS updates view
The system SHALL provide a Console view for reading recent RSS/Atom updates from friend links using a subscription sidebar and a primary article list.

#### Scenario: Recent updates are displayed
- **WHEN** the user opens the RSS updates view
- **THEN** the Console displays recent cached feed items with title, source link, publication time, summary, and external article URL

#### Scenario: Subscription sidebar is displayed
- **WHEN** the user opens the RSS updates view
- **THEN** the Console displays an "all updates" entry and subscribed links in a left-side subscription list
- **AND** subscribed link entries include only links with RSS tracking enabled
  and at least one feed URL configured

#### Scenario: Link with multiple feed URLs appears once
- **WHEN** a subscribed link has multiple configured feed URLs
- **THEN** the Console displays one subscription entry for that link

#### Scenario: Recent updates are filtered by subscription
- **WHEN** the user selects a subscribed link from the subscription list
- **THEN** the Console reloads the article list with that link selected as the link filter
- **AND** the article list includes cached items from all configured feed URLs
  under that link

#### Scenario: All updates are selected
- **WHEN** the user selects the all-updates entry from the subscription list
- **THEN** the Console clears the link filter and reloads the article list across all subscribed links

#### Scenario: Recent updates are filtered by read state
- **WHEN** the user selects all, unread, or read from the read-state tabs above the article list
- **THEN** the Console reloads the recent updates list with that read-state filter

#### Scenario: Group filtering is not exposed
- **WHEN** the user opens the RSS updates view
- **THEN** the Console does not display a group filter in the RSS updates browsing controls

#### Scenario: Feed status is visible on a link
- **WHEN** a link has RSS tracking configured
- **THEN** the Console displays whether the latest refresh succeeded, failed, or
  partially failed across that link's configured feed URLs

#### Scenario: Item text is rendered safely
- **WHEN** a feed item title or summary contains HTML markup
- **THEN** the Console renders it as sanitized or plain text content

#### Scenario: Reader layout adapts to narrow viewports
- **WHEN** the Console viewport cannot comfortably fit the subscription list and article list side by side
- **THEN** the Console keeps subscription selection and article browsing usable without overlapping controls or text

### Requirement: Console current-list mark-read action
The system SHALL allow Console users to mark all unread RSS/Atom feed items in the
primary friend-link feed list as read after confirmation, using a backend bulk operation
scoped to all subscriptions or the selected link subscription.

#### Scenario: All subscription unread items are marked read
- **WHEN** the all-updates subscription is selected
- **AND** the user activates the mark-all-read action
- **AND** the user confirms the action
- **THEN** the system marks all unread cached feed items across all subscriptions as read
- **AND** the system reloads the primary feed list using the active read-state filter

#### Scenario: Selected subscription unread items are marked read
- **WHEN** a link subscription is selected
- **AND** the user activates the mark-all-read action
- **AND** the user confirms the action
- **THEN** the system marks all unread cached feed items for that selected link as read
- **AND** cached feed items for other links keep their existing read state
- **AND** the system reloads the primary feed list using the active subscription and read-state filters

#### Scenario: Confirmation explains bulk scope
- **WHEN** the user activates the mark-all-read action
- **THEN** the system displays a confirmation dialog before updating read state
- **AND** the dialog identifies whether all subscriptions or the selected subscription will be affected
- **AND** the dialog does not describe the action as limited to currently loaded items

#### Scenario: No unread items are reported without error
- **WHEN** the user confirms the mark-all-read action
- **AND** the backend bulk operation updates 0 items
- **THEN** the Console reports that there are no unread items to mark as read for the chosen scope
- **AND** the system does not treat the result as a failed request

### Requirement: Feed page remote refresh
The system SHALL allow Console users to trigger remote RSS or Atom refreshes from
the friend-link feed page without confusing remote feed refresh with cache-only
item reload.

#### Scenario: Current subscription is refreshed from the feed page
- **WHEN** a user selects an RSS-enabled link on the friend-link feed page and triggers the current-subscription refresh action
- **THEN** the system refreshes the selected link's configured feed URLs through the manual feed refresh flow
- **AND** the system reloads the cached feed item list for the active filters after the remote refresh completes

#### Scenario: Current subscription refresh requires a selected subscription
- **WHEN** no RSS subscription is selected on the friend-link feed page
- **THEN** the system does not present an enabled current-subscription refresh action

#### Scenario: All subscriptions are refreshed from the feed page
- **WHEN** a user triggers the all-subscriptions refresh action on the friend-link feed page
- **THEN** the system attempts to refresh every RSS-enabled link currently listed as a subscription
- **AND** the system reloads the cached feed item list for the active filters after the remote refresh completes

#### Scenario: All-subscription refresh keeps partial success
- **WHEN** an all-subscriptions refresh encounters a failure for one subscription
- **THEN** the system continues attempting refreshes for the remaining subscriptions
- **AND** the system reports that at least one subscription failed without hiding successful refreshes

#### Scenario: Cache-only reload is clearly labeled
- **WHEN** the friend-link feed page provides an action that only reloads cached feed items without fetching remote feed URLs
- **THEN** the action label does not imply remote RSS or Atom refresh

### Requirement: Console saved item workflows
The system SHALL expose favorite and read-later as independent saved-item workflows in the Console RSS
updates view without interrupting the primary subscription-and-read-state article browsing flow, and
their header entries SHALL display exact global counts of visible saved items.

#### Scenario: User toggles favorite from the updates list
- **WHEN** the user toggles favorite on a feed item in the RSS updates view
- **THEN** the Console updates the item state and reflects the new favorite state in the list
- **AND** it refreshes the item count summary after the update succeeds

#### Scenario: User opens the favorites list
- **WHEN** the user activates the favorite entry from the RSS updates page header
- **THEN** the Console displays favorite feed items in a separate list without replacing the main RSS
  updates list
- **AND** the header entry displays the exact global count of non-hidden favorite items

#### Scenario: Saved-item counts show a stable placeholder before the first response
- **WHEN** the shared RSS item count summary is initially loading without resolved data
- **THEN** the read-later, favorite, and hidden header entries each display `(0)`
- **AND** the entries remain usable while the summary resolves

#### Scenario: Saved-item counts stay stable during background refetch
- **WHEN** the shared RSS item count summary is refetching after a resolved response
- **THEN** the read-later, favorite, and hidden header entries retain their last resolved counts
- **AND** the entries replace those counts with the refreshed values when the refetch resolves

#### Scenario: User toggles read-later from the updates list
- **WHEN** the user toggles read-later on a feed item in the RSS updates view
- **THEN** the Console updates the item state and reflects the new read-later state in the list
- **AND** it refreshes the item count summary after the update succeeds

#### Scenario: User views read-later items
- **WHEN** the user activates a read-later entry from the RSS updates view
- **THEN** the Console displays read-later feed items in a separate list without inserting the read-later
  list above the primary article list
- **AND** the header entry displays the exact global count of non-hidden read-later items

#### Scenario: User opens a read-later item
- **WHEN** the user opens the external article URL for a read-later feed item
- **THEN** the Console marks the item as read and removes it from read-later while preserving favorite
  state
- **AND** it refreshes the item count summary after the read-later state is removed

#### Scenario: Saved entries exclude hidden items
- **WHEN** the user views the favorite or read-later entry and matching items include hidden rows
- **THEN** the displayed count and opened list exclude the hidden rows
- **AND** the hidden entry remains the separate workflow for those rows

#### Scenario: Primary feed controls exclude saved-state and group controls
- **WHEN** the user views the primary RSS updates browsing controls
- **THEN** the Console offers subscription selection and read-state tabs without group, favorite, or
  read-later dropdown filters

### Requirement: Feed unread summary API
The system SHALL expose a lightweight Console API operation that reports visible unread RSS/Atom
feed item counts without requiring the Console to load feed item pages.

#### Scenario: Aggregate unread count is returned
- **WHEN** the Console requests the RSS unread summary
- **THEN** the system returns the number of non-hidden cached feed items whose read state is false
  across all RSS subscriptions

#### Scenario: Per-link unread counts are returned
- **WHEN** the Console requests the RSS unread summary
- **THEN** the system returns non-hidden unread cached feed item counts keyed by link metadata name
- **AND** each per-link count includes only non-hidden cached feed items associated with that link

#### Scenario: Read items are excluded
- **WHEN** cached feed items for a link include read, unread, visible, and hidden states
- **THEN** the unread summary counts only items whose read state and hidden state are both false

#### Scenario: Missing unread items produce zero counts
- **WHEN** the unread summary does not include a per-link count for a subscribed link
- **THEN** the Console treats that link's visible unread count as zero

### Requirement: Console subscription unread counts
The Console RSS updates view SHALL use unread item counts as the primary right-side numeric signal in the subscription sidebar.

#### Scenario: All-updates entry shows aggregate unread count
- **WHEN** the user opens the RSS updates view
- **THEN** the "全部动态" subscription entry displays the aggregate unread count from the RSS unread summary
- **AND** the entry does not use total cached item count as its sidebar number

#### Scenario: Subscription entry shows link unread count
- **WHEN** the user opens the RSS updates view
- **AND** a subscribed link has unread cached feed items
- **THEN** that subscription entry displays the unread count for that link

#### Scenario: Subscription entry without unread items is quiet
- **WHEN** the user opens the RSS updates view
- **AND** a subscribed link has no unread cached feed items
- **THEN** that subscription entry does not show a prominent unread count

#### Scenario: Sidebar does not show per-link health badges
- **WHEN** the user opens the RSS updates view
- **THEN** subscribed link entries in the sidebar do not use the right-side slot for RSS refresh health badges

#### Scenario: Selected-source metadata keeps cache context
- **WHEN** a user selects a subscription or the all-updates entry
- **THEN** the selected RSS updates header continues to show cache context such as subscription count, feed URL count, cached item count, or unread count

### Requirement: Console RSS status details
The Console RSS updates view SHALL display RSS refresh health near the selected source title and allow users to inspect aggregate and per-feed status details.

#### Scenario: Selected link status badge is displayed in the header
- **WHEN** the user selects a subscribed link
- **THEN** the RSS updates header displays a status badge for that link based on the latest aggregate and per-feed RSS status
- **AND** the sidebar entry for that link remains focused on unread count

#### Scenario: All-updates status badge summarizes subscriptions
- **WHEN** the user selects the all-updates entry
- **THEN** the RSS updates header displays an aggregate status badge for the loaded RSS-enabled subscriptions

#### Scenario: Link status details are opened
- **WHEN** the user activates the status badge while a subscribed link is selected
- **THEN** the Console opens a details modal for that link
- **AND** the modal displays configured feed URLs, aggregate RSS status, cached item count, unread item count, last fetched time, last success time, latest published time, failure count, and last error when available

#### Scenario: Per-feed URL status details are shown
- **WHEN** the selected link has multiple configured feed URLs
- **AND** the user opens the status details modal
- **THEN** the modal displays each feed URL's last fetched time, last success time, latest published time, cached item count, failure count, and last error when available

#### Scenario: Aggregate status details are opened
- **WHEN** the user activates the status badge while the all-updates entry is selected
- **THEN** the Console opens a details modal summarizing subscription count, cached item count, unread item count, and subscriptions with warning or failure states

#### Scenario: Status details handle waiting subscriptions
- **WHEN** a subscription has RSS enabled but no successful refresh status yet
- **THEN** the status badge and details modal represent that subscription as waiting rather than failed

### Requirement: Feed item hidden state
The system SHALL store a reversible site-level hidden state for each cached RSS/Atom feed item and
SHALL scope that state to the item's exact stable ID.

#### Scenario: New feed item defaults to visible
- **WHEN** the system caches a feed item that has not been seen before
- **THEN** the item is stored with hidden state set to false

#### Scenario: Existing hidden state survives refresh
- **WHEN** a subsequent refresh returns a feed item with the same stable ID as a hidden cached item
- **THEN** the system updates refreshed item content without changing the hidden state
- **AND** it preserves the existing read, favorite, and read-later states

#### Scenario: Unhide preserves saved and read states
- **WHEN** the Console changes a hidden feed item to visible
- **THEN** the system preserves that item's read, favorite, and read-later states

#### Scenario: Different stable identity is not implicitly hidden
- **WHEN** a source entry receives a different stable ID because its feed URL or source-local
  identity changes
- **THEN** the system treats it as a different visible cached item
- **AND** the system does not infer hidden state from URL, content hash, or another feed item

### Requirement: SQLite hidden-state startup compatibility
The system SHALL add hidden-state storage to new and existing SQLite feed databases idempotently
without changing the current SQLite schema version.

#### Scenario: New SQLite database includes hidden state
- **WHEN** the plugin initializes a new SQLite feed database
- **THEN** the feed item table includes a non-null hidden column whose default is false
- **AND** the database keeps the current schema version

#### Scenario: Existing database is opened without hidden state
- **WHEN** the plugin opens a valid existing feed database whose feed item table lacks the hidden
  column
- **THEN** schema initialization adds the hidden column before feed item operations become available
- **AND** every existing feed item defaults to visible
- **AND** the database keeps the current schema version

#### Scenario: Compatible database is opened again
- **WHEN** schema initialization finds that the hidden column already exists
- **THEN** it does not attempt to add the column again
- **AND** existing hidden values remain unchanged

#### Scenario: User restores an older database
- **WHEN** the user restores a valid current-version database whose feed item table lacks the hidden
  column before starting the plugin
- **THEN** opening the restored active database adds the hidden column idempotently
- **AND** the restored feed items remain available and default to visible

#### Scenario: Hidden column initialization fails
- **WHEN** adding the hidden column or its supporting index fails
- **THEN** RSS storage remains unavailable for that plugin run
- **AND** the system does not isolate, replace, or clear the otherwise valid database as corrupt
- **AND** startup retries the compatibility step on the next plugin run

### Requirement: Hidden feed item Console queries
The system SHALL let authenticated Console clients list hidden or visible cached feed items with
cursor pagination and obtain exact global hidden, favorite, and read-later counts from the shared RSS
item count summary.

#### Scenario: Hidden filter is omitted
- **WHEN** the Console lists feed items without a hidden query parameter
- **THEN** the system treats the requested hidden state as false
- **AND** the result contains no hidden items

#### Scenario: Hidden items are listed
- **WHEN** the Console lists feed items with hidden state set to true
- **THEN** the system returns only hidden items ordered and cursor-paginated using the normal feed
  item ordering

#### Scenario: Hidden filter combines with existing filters
- **WHEN** the Console lists feed items with hidden state and any supported link, group, read,
  favorite, or read-later filters
- **THEN** the system applies every filter before cursor pagination

#### Scenario: Hidden item count is requested
- **WHEN** an authorized Console client requests the shared RSS item count summary
- **THEN** the system returns exact global `hiddenCount`, `favoriteCount`, and `readLaterCount` values
- **AND** `hiddenCount` includes every hidden cached item while the saved counts exclude hidden items
- **AND** it does not require loading a feed item page

### Requirement: Feed item hidden-state command
The system SHALL expose one authenticated Console command that sets hidden state for an explicit
set of stable feed item IDs in one SQLite transaction.

#### Scenario: One item is hidden
- **WHEN** the Console submits one existing visible item ID with the desired hidden state true
- **THEN** the system hides that item
- **AND** the response reports one requested item and one updated item

#### Scenario: Selected items are hidden together
- **WHEN** the Console submits multiple distinct existing visible item IDs with the desired hidden
  state true
- **THEN** the system hides all selected items in one transaction
- **AND** the response reports the deduplicated requested count and actual updated count

#### Scenario: Selected items are unhidden together
- **WHEN** the Console submits existing hidden item IDs with the desired hidden state false
- **THEN** the system makes those items visible in one transaction
- **AND** their existing read, favorite, and read-later states remain unchanged

#### Scenario: Duplicate IDs are submitted
- **WHEN** the request contains the same non-blank item ID more than once
- **THEN** the system applies the requested state once for that ID
- **AND** the requested count includes that ID once

#### Scenario: Empty ID set is submitted
- **WHEN** the request contains no item IDs
- **THEN** the system rejects the request as invalid without changing feed items

#### Scenario: Requested item is already in the desired state
- **WHEN** an existing item already has the requested hidden state
- **THEN** the operation succeeds without changing that row
- **AND** the item is not included in the updated count

#### Scenario: Requested item no longer exists
- **WHEN** the request includes an unknown item ID alongside zero or more existing IDs
- **THEN** the system ignores the unknown ID
- **AND** it still applies the requested state to existing IDs
- **AND** the response requested count still includes the deduplicated unknown ID

#### Scenario: Batch update fails in storage
- **WHEN** a storage error occurs while changing one or more requested items
- **THEN** the system rolls back every hidden-state change from that request
- **AND** it returns the existing RSS storage-unavailable failure contract

### Requirement: Hidden feed item visibility and accounting
The system SHALL exclude hidden feed items from normal reading and public visibility while retaining
them as physical cached items.

#### Scenario: Normal Console list excludes hidden items
- **WHEN** the Console loads the primary feed list, favorite list, or read-later list
- **THEN** the result excludes hidden items even when they match the other requested states

#### Scenario: Public REST query excludes hidden items
- **WHEN** an anonymous client queries public RSS/Atom feed items
- **THEN** the response excludes hidden items
- **AND** the public item model does not expose hidden state

#### Scenario: Theme Finder excludes hidden items
- **WHEN** a theme obtains RSS/Atom feed items through the Finder
- **THEN** Finder results exclude hidden items
- **AND** the theme cannot request hidden items

#### Scenario: Cache counts include hidden items
- **WHEN** the system calculates physical per-feed, per-link, aggregate, or cleanup-result cache
  counts
- **THEN** those counts include hidden items

#### Scenario: Hidden items keep a feed cache non-empty
- **WHEN** a feed URL has hidden cached items and usable fresh conditional validators
- **THEN** refresh treats the local cache as non-empty when deciding whether to send conditional
  request headers

### Requirement: Hidden feed item retention protection
The system SHALL protect hidden feed items from normal RSS/Atom cache retention while preserving
Link deletion cleanup.

#### Scenario: Age limit excludes hidden items
- **WHEN** retention cleanup deletes cached items older than the configured age limit
- **THEN** it does not delete hidden items

#### Scenario: Per-link limit excludes hidden items
- **WHEN** retention cleanup deletes excess cached items for a link
- **THEN** it deletes only items that are not hidden, favorite, or read-later

#### Scenario: Global limit excludes hidden items
- **WHEN** retention cleanup deletes excess cached items globally
- **THEN** it deletes only items that are not hidden, favorite, or read-later

#### Scenario: Link deletion removes hidden items
- **WHEN** a `Link` enters deletion with hidden cached feed items
- **THEN** the system removes those hidden items with the rest of that Link's feed cache before
  deletion is finalized

### Requirement: Console hidden feed item workflow
The Console RSS updates view SHALL provide focused single-item and explicit-selection workflows for
hiding and restoring cached feed items, and its header entry SHALL display the exact hidden count from
the shared RSS item count summary.

#### Scenario: User hides one item
- **WHEN** the user activates hide on one primary-list item and confirms the action
- **THEN** the Console hides the item and removes it from the normal list

#### Scenario: User enters batch hide mode
- **WHEN** the user activates batch hide mode on the primary feed list
- **THEN** the Console shows selection controls for currently loaded items
- **AND** it offers select-all-loaded, cancel, and hide-selected actions

#### Scenario: User selects all loaded items
- **WHEN** the user activates select-all-loaded in batch hide mode
- **THEN** the Console selects only feed items currently loaded in the client
- **AND** it does not select unloaded items that match the current filters

#### Scenario: User confirms batch hide
- **WHEN** the user confirms hiding selected loaded items
- **THEN** the Console submits their explicit stable IDs in one batch command
- **AND** it exits selection mode after the operation succeeds

#### Scenario: Selection context changes
- **WHEN** the user changes subscription or read filters, reloads data, or completes a successful hide or
  unhide selection operation
- **THEN** the Console clears the applicable current selection

#### Scenario: User opens hidden items
- **WHEN** the user activates the "已隐藏" entry in the RSS updates page header
- **THEN** the Console opens a separate cursor-loaded list of hidden items
- **AND** the entry displays the exact `hiddenCount` from the shared RSS item count summary

#### Scenario: Hidden list keeps focused actions
- **WHEN** the Console displays a hidden feed item
- **THEN** it displays existing read, favorite, and read-later states without offering state edits
- **AND** it offers external open and single-item unhide actions

#### Scenario: User opens a hidden item article
- **WHEN** the user opens the external article URL from the hidden-item list
- **THEN** the Console keeps the item hidden, marks it read, removes it from read-later, and preserves
  favorite state
- **AND** it refreshes the item count summary after the read-later state is removed

#### Scenario: User unhides one item
- **WHEN** the user activates single-item unhide
- **THEN** the Console performs the operation without an additional confirmation
- **AND** the item immediately becomes eligible for normal Console, public REST, and Finder results

#### Scenario: User confirms batch unhide
- **WHEN** the user selects hidden items and confirms batch unhide
- **THEN** the Console submits their explicit stable IDs in one batch command
- **AND** the restored items immediately become eligible for normal Console, public REST, and Finder
  results

#### Scenario: Destructive-looking actions require confirmation
- **WHEN** the user requests single hide, batch hide, or batch unhide
- **THEN** the Console presents a confirmation describing the selected scope before changing state

#### Scenario: Successful hidden-state mutation refreshes dependent data
- **WHEN** a hide or unhide command succeeds
- **THEN** the Console refetches normal feed queries, hidden feed queries, unread summaries, and the
  shared RSS item count summary
- **AND** it reports success without duplicating Halo's global HTTP failure feedback

### Requirement: Console RSS item count summary API
The system SHALL expose a read-only Console API operation at
`GET /apis/console.api.link.halo.run/v1alpha1/rss/items/-/summary` that returns the exact global
counts for hidden, favorite, and read-later cached RSS/Atom feed items without loading item pages.

#### Scenario: Summary returns all three counts
- **WHEN** an authorized Console client requests the RSS item count summary
- **THEN** the response contains `hiddenCount`, `favoriteCount`, and `readLaterCount`
- **AND** all three fields are numeric, including when their value is zero

#### Scenario: Hidden count includes every hidden item
- **WHEN** cached feed items include hidden items with different read, favorite, and read-later states
- **THEN** `hiddenCount` counts every item whose hidden state is true
- **AND** it does not depend on the item's read, favorite, or read-later state

#### Scenario: Saved counts include visible items only
- **WHEN** cached feed items include visible and hidden favorite or read-later items
- **THEN** `favoriteCount` counts only items whose hidden and favorite states are false and true
- **AND** `readLaterCount` counts only items whose hidden and read-later states are false and true
- **AND** a visible item marked both favorite and read-later contributes independently to both counts

#### Scenario: Summary is global
- **WHEN** the Console requests the item count summary while a subscription or read-state filter is
  selected in the primary feed view
- **THEN** the response counts all cached feed items across all subscriptions
- **AND** it does not apply the selected subscription or read-state filter

#### Scenario: Summary requires view permission
- **WHEN** a user with `plugin:links:view` requests the item count summary
- **THEN** the request is authorized
- **AND** the operation does not require `plugin:links:manage`

### Requirement: RSS unsubscribe data cleanup
The system SHALL remove operational RSS data owned by a Link when that Link is no longer configured
as an enabled RSS subscription.

#### Scenario: User disables an enabled subscription
- **WHEN** a Link with `spec.rss.enabled` set to `true` is updated so that
  `spec.rss.enabled` is `false`
- **THEN** the system excludes that Link from subsequent RSS refreshes
- **AND** the system removes every cached feed item whose link name matches that Link
- **AND** the system clears the Link's `status.rss`
- **AND** the system preserves the Link's configured `spec.rss.feedUrls`

#### Scenario: RSS configuration is removed
- **WHEN** an enabled Link's `spec.rss` configuration is removed
- **THEN** the system removes every cached feed item whose link name matches that Link
- **AND** the system clears the Link's `status.rss`

#### Scenario: Saved and hidden items do not survive unsubscribe
- **WHEN** an unsubscribed Link owns cached feed items marked as read, favorite, read-later, or hidden
- **THEN** the system removes those items together with the rest of that Link's feed cache

#### Scenario: Existing unsubscribed Link has stale data
- **WHEN** startup reconciliation observes a Link that is not an enabled RSS subscription and that
  Link still has cached feed items or `status.rss`
- **THEN** the system removes the stale cached items and clears `status.rss`

#### Scenario: Unsubscribe cleanup fails
- **WHEN** the feed item store fails while cleaning an unsubscribed Link
- **THEN** the system does not clear the Link's `status.rss` as though cleanup succeeded
- **AND** a later reconciliation can retry the idempotent cleanup

#### Scenario: Refresh completes after unsubscribe
- **WHEN** an RSS refresh begins while a Link is enabled and the Link is unsubscribed before that
  refresh completes
- **THEN** the refresh does not leave cached feed items for that Link
- **AND** the refresh does not restore `status.rss`

#### Scenario: Subscription is enabled again
- **WHEN** a previously unsubscribed Link is enabled again with one or more feed URLs
- **THEN** the existing initial refresh flow fetches the subscription into an empty Link cache
- **AND** the system derives new RSS runtime status from that refresh

#### Scenario: Subscription is re-enabled while cleanup is completing
- **WHEN** an unsubscribed Link is enabled again while its previous RSS cleanup is still running
- **THEN** cleanup completes before the re-enabled subscription writes new cached feed items
- **AND** cleanup does not remove items or runtime status produced by the new refresh

### Requirement: Console RSS unsubscribe confirmation
The Console SHALL warn administrators before saving a Link change that ends an enabled RSS
subscription.

#### Scenario: Administrator confirms unsubscribe
- **WHEN** an administrator saves a Link after changing RSS from enabled to disabled
- **THEN** the Console asks for confirmation that all cached RSS items, including saved and hidden
  items, will be permanently removed
- **AND** after confirmation the Console submits the Link update
- **AND** after a successful update the Console invalidates affected Link, feed item, unread, and
  item-summary queries

#### Scenario: Administrator cancels unsubscribe
- **WHEN** an administrator cancels the RSS unsubscribe confirmation
- **THEN** the Console does not submit the Link update

#### Scenario: Administrator edits an already disabled subscription
- **WHEN** an administrator saves other changes to a Link whose RSS subscription was already disabled
- **THEN** the Console does not show the unsubscribe confirmation
