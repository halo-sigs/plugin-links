import type { LinkFormState } from "@/types";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { describe, expect, it, vi } from "vitest";
import { defineComponent } from "vue";
import GroupForm from "../GroupForm.vue";
import LinkForm from "../LinkForm.vue";

vi.mock("@/api", () => ({
  linkAiApiClient: { ai: {} },
  linksConsoleApiClient: { feed: {}, link: {} },
  linksCoreApiClient: {},
  linksPublicApiClient: {},
}));

vi.mock("@/composables/use-group-fetch", () => ({
  useLinkGroupFetch: () => ({ data: { value: [] } }),
}));

const FormKitStub = defineComponent({
  name: "FormKit",
  props: {
    type: String,
  },
  emits: ["submit"],
  template: "<div><slot /></div>",
});

describe("form annotations submission", () => {
  it("waits for annotations validation before submitting LinkForm", async () => {
    const pending = deferred();
    const wrapper = mount(LinkForm, {
      props: {
        name: "link-a",
        mode: "edit",
        formState: {
          url: "https://example.com",
          displayName: "Example",
        },
      },
      global: {
        stubs: annotationsStubs(pending.promise, false),
      },
    });
    await flushPromises();

    submitForm(wrapper);
    await flushPromises();
    expect(wrapper.emitted("submit")).toBeUndefined();

    pending.resolve();
    await flushPromises();
    const events = wrapper.emitted("submit");
    expect(events).toHaveLength(1);
    expect((events![0][0] as LinkFormState).annotations).toEqual({ resolved: "yes" });
    wrapper.unmount();
  });

  it("waits for annotations validation before submitting GroupForm", async () => {
    const pending = deferred();
    const wrapper = mount(GroupForm, {
      props: {
        formState: { displayName: "Friends" },
      },
      global: {
        stubs: annotationsStubs(pending.promise, false),
      },
    });

    submitForm(wrapper, { displayName: "Friends" });
    await flushPromises();
    expect(wrapper.emitted("submit")).toBeUndefined();

    pending.resolve();
    await flushPromises();
    const events = wrapper.emitted("submit");
    expect(events).toHaveLength(1);
    expect(events![0][0]).toMatchObject({
      displayName: "Friends",
      annotations: { resolved: "yes" },
    });
    wrapper.unmount();
  });

  it("does not submit when annotations validation fails after awaiting", async () => {
    const pending = deferred();
    const wrapper = mount(GroupForm, {
      props: {
        formState: { displayName: "Friends" },
      },
      global: {
        stubs: annotationsStubs(pending.promise, true),
      },
    });

    submitForm(wrapper, { displayName: "Friends" });
    pending.resolve();
    await flushPromises();

    expect(wrapper.emitted("submit")).toBeUndefined();
    wrapper.unmount();
  });
});

function annotationsStubs(pending: Promise<void>, invalid: boolean) {
  const AnnotationsFormStub = defineComponent({
    name: "AnnotationsForm",
    data() {
      return {
        annotations: {},
        customAnnotations: {},
        customFormInvalid: false,
        specFormInvalid: false,
      };
    },
    methods: {
      async handleSubmit() {
        await pending;
        if (invalid) {
          this.specFormInvalid = true;
          return;
        }
        this.annotations = { resolved: "yes" };
      },
    },
    template: "<div />",
  });
  return {
    AnnotationsForm: AnnotationsFormStub,
    FormKit: FormKitStub,
    VButton: true,
    VLoading: true,
  };
}

function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>((complete) => {
    resolve = complete;
  });
  return { promise, resolve };
}

function submitForm(wrapper: VueWrapper, data: Record<string, unknown> = {}) {
  const form = wrapper.findAllComponents(FormKitStub).find((candidate) => candidate.props("type") === "form");
  if (!form) {
    throw new Error("FormKit form not found");
  }
  form.vm.$emit("submit", data);
}
