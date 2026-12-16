<script lang="ts" setup>
import type { LinkFeedItem } from "@/api/generated";
import type { LinkFeedItems } from "@/composables/use-link-feed";
import { VButton, VEmpty, VLoading } from "@halo-dev/components";
import { useIntersectionObserver } from "@vueuse/core";
import { computed, shallowRef, useTemplateRef, watch } from "vue";
import LinkFeedItemCard from "./LinkFeedItemCard.vue";

const props = withDefaults(
  defineProps<{
    feed: LinkFeedItems;
    sourceName: (linkName?: string) => string;
    emptyText: string;
    compact?: boolean;
    itemActionMode?: "all" | "favorite-only" | "hidden";
    selectable?: boolean;
    selectedIds?: string[];
    hideable?: boolean;
    unhideable?: boolean;
  }>(),
  {
    itemActionMode: "all",
    selectedIds: () => [],
  },
);

const emit = defineEmits<{
  (event: "toggle-select", item: LinkFeedItem): void;
  (event: "hide", item: LinkFeedItem): void;
  (event: "unhide", item: LinkFeedItem): void;
}>();

const selectedIdSet = computed(() => new Set(props.selectedIds));

const loadMoreTrigger = useTemplateRef<HTMLElement>("loadMoreTrigger");
const isLoadMoreTriggerVisible = shallowRef(false);
const items = computed(() => props.feed.items.value);
const hasNext = computed(() => props.feed.hasNext.value);
const isLoading = computed(() => props.feed.isLoading.value);
const isLoadingMore = computed(() => props.feed.isLoadingMore.value);

const { isSupported: isIntersectionObserverSupported } = useIntersectionObserver(
  loadMoreTrigger,
  ([entry]) => {
    isLoadMoreTriggerVisible.value = !!entry?.isIntersecting;
  },
  {
    rootMargin: "160px 0px",
  },
);

watch([isLoadMoreTriggerVisible, hasNext, isLoading, isLoadingMore], () => {
  if (!isLoadMoreTriggerVisible.value || !hasNext.value || isLoading.value || isLoadingMore.value) {
    return;
  }
  props.feed.fetchNextPage();
});
</script>

<template>
  <VLoading v-if="isLoading && !items.length" />

  <VEmpty v-else-if="!items.length" class=":uno: feed-empty" size="sm" :show-image="false" :title="emptyText" />

  <div v-else class=":uno: feed-stream" :class="{ ':uno: feed-stream--compact': compact }">
    <LinkFeedItemCard
      v-for="item in items"
      :key="item.id"
      :compact="compact"
      :item="item"
      :item-action-mode="itemActionMode"
      :source-name="sourceName(item.linkName)"
      :selectable="selectable"
      :selected="!!item.id && selectedIdSet.has(item.id)"
      :hideable="hideable"
      :unhideable="unhideable"
      @toggle-select="emit('toggle-select', item)"
      @hide="emit('hide', item)"
      @unhide="emit('unhide', item)"
    />

    <div v-if="hasNext || isLoadingMore" ref="loadMoreTrigger" class=":uno: feed-stream__footer">
      <span v-if="isLoadingMore" class=":uno: feed-stream__loading" role="status">加载中...</span>
      <VButton v-else-if="hasNext && !isIntersectionObserverSupported" @click="feed.fetchNextPage()">加载更多</VButton>
    </div>
  </div>
</template>

<style scoped>
@layer halo-plugins.PluginLinks {
  .feed-empty {
    min-height: 13rem;
    border: 1px dashed var(--ui-color-border-strong);
    border-radius: 8px;
    background:
      linear-gradient(180deg, var(--ui-color-surface), var(--ui-color-surface-subtle)),
      repeating-linear-gradient(
        135deg,
        color-mix(in oklab, var(--ui-color-foreground) 3.5%, transparent) 0 1px,
        transparent 1px 12px
      );
  }

  .feed-stream {
    overflow: hidden;
    border: 1px solid var(--ui-color-border);
    border-radius: 8px;
    background: var(--ui-color-surface);
    box-shadow: var(--ui-shadow-xs);
  }

  .feed-stream--compact {
    border-radius: 8px;
  }

  .feed-stream__footer {
    min-height: 3rem;
    display: flex;
    align-items: center;
    justify-content: center;
    border-top: 1px solid var(--ui-color-border);
    background: var(--ui-color-surface-subtle);
    padding: 0.75rem;
  }

  .feed-stream__loading {
    color: var(--ui-color-foreground-muted);
    font-size: 0.75rem;
    line-height: 1rem;
  }
}
</style>
