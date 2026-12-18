<script lang="ts" setup>
import type { LinkFeedStatusTone } from "@/composables/link-feed-status";
import { VButton } from "@halo-dev/components";
import { computed } from "vue";
import Rss2FillIcon from "~icons/mingcute/rss-2-fill";

const props = defineProps<{
  description: string;
  label: string;
  tone: LinkFeedStatusTone;
}>();

const emit = defineEmits<{
  (event: "open"): void;
}>();

const tooltipContent = computed(() => `${props.label}：${props.description}。点击查看详情`);

const toneColor = computed(() => {
  switch (props.tone) {
    case "success":
      return "success";
    case "warning":
      return "warning";
    case "danger":
      return "danger";
    default:
      return "neutral";
  }
});
</script>

<template>
  <VButton
    :color="toneColor"
    variant="ghost"
    shape="circle"
    size="sm"
    :label="tooltipContent"
    @click="emit('open')"
  >
    <template #icon>
      <Rss2FillIcon />
    </template>
  </VButton>
</template>
