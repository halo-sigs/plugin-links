import presetHaloDesignTokens from "@halo-dev/design-tokens/unocss";
import { defineConfig, presetWind4, transformerCompileClass } from "unocss";

const PLUGIN_ID = "PluginLinks";

const wind4Options = {
  dark: {
    dark: '[data-theme="dark"]',
  },
  variablePrefix: `${PLUGIN_ID}-`,
  preflights: {
    reset: false,
    theme: false,
    property: false,
  },
} as const;

const wind4Preset = presetWind4(wind4Options);
const haloPresetRaw = presetHaloDesignTokens({ preset: "wind4" });
const haloPreset = {
  name: haloPresetRaw.name,
  theme: haloPresetRaw.theme,
  shortcuts: haloPresetRaw.shortcuts,
};

interface TextToken {
  fontSize: string;
  lineHeight: string;
}

interface ThemeTokens {
  font: Record<string, string>;
  text: Record<string, TextToken>;
  spacing: Record<string, string>;
  radius: Record<string, string>;
  shadow: Record<string, string | string[]>;
  fontWeight: Record<string, string>;
  tracking: Record<string, string>;
  ease: Record<string, string>;
  default: {
    transition: {
      duration: string;
      timingFunction: string;
    };
  };
}

const wind4Theme = wind4Preset.theme as ThemeTokens;
const haloTheme = haloPreset.theme as {
  font: Record<string, string>;
  text: Record<string, TextToken>;
  spacing: Record<string, string>;
  radius: Record<string, string>;
  shadow: Record<string, string>;
};

const themeVariableMap = new Map<string, string>();

themeVariableMap.set("--spacing", `var(--spacing, ${wind4Theme.spacing.DEFAULT})`);

for (const [name, value] of Object.entries({ ...wind4Theme.radius, ...haloTheme.radius })) {
  themeVariableMap.set(`--radius-${name}`, value);
}

for (const [name, value] of Object.entries({ ...wind4Theme.font, ...haloTheme.font })) {
  themeVariableMap.set(`--font-${name}`, value);
}

for (const [name, value] of Object.entries({ ...wind4Theme.text, ...haloTheme.text })) {
  if (name in haloTheme.text) {
    themeVariableMap.set(`--text-${name}-fontSize`, value.fontSize);
    themeVariableMap.set(`--text-${name}-lineHeight`, value.lineHeight);
  } else {
    themeVariableMap.set(`--text-${name}-fontSize`, `var(--text-${name}, ${value.fontSize})`);
    themeVariableMap.set(`--text-${name}-lineHeight`, `var(--text-${name}--line-height, ${value.lineHeight})`);
  }
}

for (const [name, value] of Object.entries(haloTheme.spacing)) {
  themeVariableMap.set(`--spacing-${name}`, value);
}

for (const [name, value] of Object.entries({ ...wind4Theme.shadow, ...haloTheme.shadow })) {
  if (typeof value === "string") {
    themeVariableMap.set(`--shadow-${name}`, value);
  }
}

for (const [name, value] of Object.entries(wind4Theme.fontWeight)) {
  themeVariableMap.set(`--fontWeight-${name}`, `var(--font-weight-${name}, ${value})`);
}

for (const [name, value] of Object.entries(wind4Theme.tracking)) {
  themeVariableMap.set(`--tracking-${name}`, `var(--tracking-${name}, ${value})`);
}

for (const [name, value] of Object.entries(wind4Theme.ease)) {
  if (name === "DEFAULT") {
    themeVariableMap.set("--ease-DEFAULT", `var(--ease-in-out, ${value})`);
  } else if (name === "linear") {
    themeVariableMap.set("--ease-linear", value);
  } else {
    themeVariableMap.set(`--ease-${name}`, `var(--ease-${name}, ${value})`);
  }
}

themeVariableMap.set(
  "--default-transition-duration",
  `var(--default-transition-duration, ${wind4Theme.default.transition.duration})`,
);
themeVariableMap.set(
  "--default-transition-timingFunction",
  `var(--default-transition-timing-function, ${wind4Theme.default.transition.timingFunction})`,
);

const themeVariableRE = /var\((--[a-zA-Z0-9_-]+)\)/g;

function resolveThemeVariables(value: string) {
  return value.replace(themeVariableRE, (match, name: string) => themeVariableMap.get(name) ?? match);
}

export default defineConfig({
  presets: [presetWind4(wind4Options), haloPreset],
  theme: {
    shadow: {
      DEFAULT: "var(--ui-shadow-xs)",
    },
    animation: {
      keyframes: {
        [`${PLUGIN_ID}-flash`]: "{from,50%,to{opacity:1}25%,75%{opacity:0}}",
      },
    },
    breakpoints: {
      sm: "640px",
      md: "768px",
      lg: "1024px",
      xl: "1280px",
      "2xl": "1536px",
      "3xl": "1920px",
      "4xl": "2400px",
      "5xl": "3000px",
    },
  },
  postprocess: (util) => {
    if (util.layer === "properties") {
      return;
    }
    for (const entry of util.entries) {
      if (typeof entry[1] === "string") {
        entry[1] = resolveThemeVariables(entry[1]);
      }
    }
  },
  outputToCssLayers: {
    cssLayerName: (layer) => (layer === "properties" ? null : `halo-plugins.${PLUGIN_ID}.${layer}`),
  },
  transformers: [transformerCompileClass()],
});
