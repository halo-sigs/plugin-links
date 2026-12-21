<script lang="ts" setup>
import type { GroupFormState } from "@/types";
import { nextTick, ref } from "vue";

const props = defineProps<{
  name?: string;
  formState?: GroupFormState;
}>();

const emit = defineEmits<{
  (event: "submit", data: GroupFormState): void;
}>();

const annotationsForm = ref();
const privateGroup = ref(props.formState?.privateGroup ?? false);

async function onSubmit(data: GroupFormState) {
  annotationsForm.value?.handleSubmit();
  await nextTick();

  const { customAnnotations, annotations, customFormInvalid, specFormInvalid } = annotationsForm.value || {};
  if (customFormInvalid || specFormInvalid) {
    return;
  }

  emit("submit", {
    ...data,
    privateGroup: privateGroup.value || undefined,
    annotations: {
      ...annotations,
      ...customAnnotations,
    },
  });
}
</script>
<template>
  <FormKit
    id="group-form"
    name="group-form"
    type="form"
    :config="{ validationVisibility: 'submit' }"
    @submit="onSubmit"
  >
    <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
      <div class=":uno: md:col-span-1">
        <div class=":uno: sticky top-0">
          <span class=":uno: text-base text-foreground font-medium"> 常规 </span>
        </div>
      </div>
      <div class=":uno: formkit-stack mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
        <FormKit
          type="text"
          name="displayName"
          :value="formState?.displayName"
          validation="required"
          label="分组名称"
        />
        <FormKit
          type="checkbox"
          name="privateGroup"
          v-model="privateGroup"
          label="设为私有"
          help="私有分组及其下所有链接和 RSS 数据仅具有链接查看权限的用户可见，其他用户不可见"
        />
      </div>
    </div>
  </FormKit>

  <div class=":uno: py-5">
    <div class=":uno: border-t border-border"></div>
  </div>

  <div class=":uno: md:grid md:grid-cols-4 md:gap-6">
    <div class=":uno: md:col-span-1">
      <div class=":uno: sticky top-0">
        <span class=":uno: text-base text-foreground font-medium"> 元数据 </span>
      </div>
    </div>
    <div class=":uno: mt-5 md:col-span-3 md:mt-0! divide-y divide-border">
      <AnnotationsForm
        :key="name"
        ref="annotationsForm"
        :value="formState?.annotations || {}"
        kind="LinkGroup"
        group="core.halo.run"
      />
    </div>
  </div>
</template>
