# Ambiantica: a visual shader studio for Iris and Minecraft Java

<p align="center">
  <img src="Logo.png" alt="Ambiantica Logo" width="260"/>
</p>

**Ambiantica** lets you build Iris shaderpacks inside **Minecraft Java 1.21.1** (**Fabric + Iris Shaders**) by wiring nodes together, much like in Blender's Shader Editor or Unreal's Material Editor. You see the result live in your world and never have to write GLSL.

> **New to Ambiantica?** The **[wiki](https://github.com/CameleonGamer/Ambiantica/wiki)** (English and French) walks you through installation, node wiring, Iris options and `.zip` export.

---

## Requirements

- **Minecraft**: `1.21.1` (Client-side mod)
- **Java**: `21+`
- **Mod Loader**: Fabric Loader (`>= 0.16.0`) + Fabric API
- **Required Mod**: **Iris Shaders** (`>= 1.7.0`, along with Sodium required by Iris)
- **Optional**: Mod Menu

---

## What it does

- **Compiles to multi-pass and 3D world shaders**:
  - Disconnected nodes produce no GLSL.
  - Splits composite passes automatically (`composite.fsh` → `composite1.fsh` → ...) and passes data between them through `colortex3`–`colortex6` for spatial post-processing.
  - Generates 3D world passes (`gbuffers_terrain`, `gbuffers_water`, `gbuffers_entities`, `gbuffers_hand`, `gbuffers_weather`, `shadow`, and `block.properties`) only when 3D lighting, PBR, shadow, rain, foliage or water nodes are active.
- **117 nodes in 11 categories, plus 18 built-in presets**:
  - ACES grading, ray-traced SSR/GI/contact shadows, Parallax Occlusion Mapping (POM), fog, clouds and auroras, custom water and caustics, PS1/CRT looks, Gaussian blur, depth of field, and conditions (biome, weather, player state).
- **Node canvas**:
  - Three wire styles (`Blender Curves`, `Straight`, `Circuit 90°`), wire thickness, an optional animated pulse along wires, collapsible drawers (`T` / `N`), minimap, marquee box selection, knife wire cut, node mute (`M`), isolate node preview (`Ctrl+Shift+Click`), smooth camera movement, and `6` UI themes + `8` accent overrides + `EN/FR` switching.
- **Reload, inspection and bug reports**:
  - Live reload (`ON/OFF`) + manual `F5`, tabbed `GLSL` code & Iris diagnostics modal, named `.ambiantica` project & user preset saving, `.zip` shaderpack export with exposed Iris Shader Options, and built-in **Bug Reporter (`F8`)** exporting `.json`/`.txt` diagnostics.

---

## Screenshots

| Studio & Live Inspector (`Vibrant 3D Shadows`) | Theme & Accent Customization |
|---|---|
| ![Ambiantica Studio Overview](docs/images/studio-overview.png) | ![Studio Preferences and Themes](docs/images/settings-themes.png) |

| Quick-Add Menu (`Cyberpunk Neon & Bloom`) | GLSL & Iris Diagnostics |
|---|---|
| ![Quick Add Popup](docs/images/quickadd-cyberpunk.png) | ![GLSL and Iris Diagnostics](docs/images/glsl-diagnostics.png) |

| In-World: Vibrant 3D Shadows & Water | In-World: Cyberpunk Neon & Bloom |
|---|---|
| ![Vibrant 3D Shadows Preview](docs/images/world-vibrant-shaders.png) | ![Cyberpunk Neon Preview](docs/images/world-cyberpunk-bloom.png) |

---

## Node library (117 nodes in 11 categories)

| Category | Examples |
|---|---|
| **Input** | `Texture Sampler`, `Time & Animation`, `Screen & UV`, `Depth & Distance`, `Sun & Moon Cycle`, `World Position`, `Camera Info`, `World Dynamics` |
| **Math** | `Math Operator`, `Mix / Lerp`, `Clamp`, `Step / Smoothstep`, `Trig Math`, `Extended Math`, `Map Range`, `Vector Math/Split/Combine`, `Float Value`, `Color Constant` |
| **Conditions & Logic** | `Biome & Climate Condition`, `World Env Condition`, `Player State Condition`, `Compare`, `Logic Gate`, `If / Else Branch`, `Multi Switch` |
| **Color** | `Color Grading`, `HSV & Vibrance`, `White Balance & Split Tone`, `Lift/Gamma/Gain`, `Channel Mixer`, `Cinematic Look`, `Tone Mapping`, `Color Blend`, `Color Ramp` |
| **Lighting & PBR** | `Toon / Cel Shading`, `Fresnel Rim`, `Specular Highlights`, `Shadow Map Light`, `Colored Glass Shadows`, `SSAO`, `PBR Material Reader`, `Parallax POM`, `RT GI / SSR / Contact Shadows`, `Block Outlines` |
| **Atmosphere & Sky** | `Custom Sun`, `Sky Gradient`, `Procedural Clouds`, `Stars & Aurora`, `Milky Way Nebula`, `Rainbow`, `Ground Mist`, `Volumetric Fog`, `Waving Foliage`, `World Curvature` |
| **Water & Fluids** | `3D Water Surface`, `Water Absorption`, `Shoreline Foam`, `Water Caustics`, `Lava Surface`, `Underwater Distortion`, `Godrays`, `Rain Puddles` |
| **Post-Processing** | `Vignette`, `Optical Bloom`, `Halation`, `Lens Flare`, `Auto Exposure`, `Anti-Aliasing`, `CAS Sharpen`, `Motion Blur`, `Chromatic Aberration`, `Glitch/VHS`, `Kuwahara`, `Depth of Field`, `Blur`, `Screen Droplets`, `CRT Scanlines` |
| **Noise & Procedural** | `Simplex Noise`, `Voronoi Noise`, `FBM Noise`, `World Noise 3D`, `Block Detail Overlay` |
| **Utility** | `Surface Mask`, `Block Material Mask`, `Depth Range Mask`, `Terrain Zone Mask`, `Shape 2D`, `Surface Geometry`, `UV Transform`, `Custom GLSL` |
| **Output / Master** | `Master Output` |

---

## Controls and shortcuts

| Action | Shortcut / Input |
|---|---|
| **Open / Close Studio In-Game** | `O` / `Esc` (Configurable in Minecraft Controls) |
| **Open Bug Reporter / Debug** | `F8` (Configurable in Minecraft Controls) |
| **Compile & Live Reload Iris** | `F5` (or `Live Reload` toolbar button) |
| **Pan Canvas** | `Left-Drag` empty space, `Middle-Drag`, or `Space` + `Left-Drag` |
| **Zoom In / Out** | `Mouse Scroll` (centered on cursor) |
| **Frame Entire Graph / Auto-Arrange** | `F` (`Fit`) / `L` (`Arrange`) |
| **Rotate 3D Camera Preview** | `Right-Drag` over canvas (>= 4 px) |
| **Quick-Add Node Menu** | `Shift` + `A` or short `Right-Click` on canvas |
| **Box Selection / Multi-Select** | `Shift` + `Left-Drag` (or `Shift` + `Click`) |
| **Knife Cut Wires** | `Ctrl` + `Left-Drag` across cables |
| **Duplicate / Delete Selection** | `Ctrl` + `D` / `Delete` or `Backspace` |
| **Collapse / Mute Selected Nodes** | `H` / `M` |
| **Isolate Node Preview** | `Ctrl` + `Shift` + `Click` on a node |
| **Toggle Library / Properties Panels** | `T` / `N` |
| **Undo / Redo** | `Ctrl` + `Z` / `Ctrl` + `Y` |
| **Exact Slider Value Entry** | Click directly on a slider's numeric readout |

---

## Building from source

Requires **Java 21**:

```bash
# Run unit tests & build remapped mod JARs
./gradlew test build

# Launch Minecraft 1.21.1 test client with Iris + Sodium + Mod Menu
./gradlew runClient
```

---

## License and AI attribution

Ambiantica is released under the **[Ambiantica Attribution, Modification & AI Provenance License (v1.0)](LICENSE)** (Ambiantica was coded entirely by AI):

- **Modification Allowed**: You are free to study, fork, and modify the source code.
- **Modification Notice Required**: Any modified distribution MUST clearly state in modified source files and in its README / release description that the code was modified.
- **Explicit AI Disclosure & Origin Credit**: If an AI modifies this code or recreates/reimplements the mod based on this project, the AI MUST explicitly disclose inside the generated/modified source code comments and project documentation that it was modified or recreated by AI and that the original codebase originates from **`https://github.com/CameleonGamer/Ambiantica`**.

See [LICENSE](LICENSE) and [NOTICE](NOTICE) for complete legal terms and third-party font attributions (DejaVu Fonts).
