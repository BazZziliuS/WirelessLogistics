# Wireless Logistics: project pages

What to fill in when creating the projects. The long description for both sites is
[description.md](description.md): it is plain Markdown with absolute image links, paste it as it is.
The icon is [docs/images/icon.png](../images/icon.png) (512 × 512, transparent).

## Common

| Field | Value |
|-------|-------|
| Name | Wireless Logistics |
| Slug / URL | `wireless-logistics` |
| Summary | Logistics without pipes: move items, fluids, energy and chemicals with a visual node graph. Integrates with AE2, Refined Storage, Create, Mekanism, Draconic Evolution and CC: Tweaked. |
| License | MIT |
| Source | https://github.com/BazZziliuS/WirelessLogistics |
| Issues | https://github.com/BazZziliuS/WirelessLogistics/issues |
| Game version | 1.21.1 |
| Loader | NeoForge |
| Environment | client and server, required on both |
| Gallery | docs/images/editor.png, docs/images/controller.png, docs/images/show_in_world.png, guide pictures from src/main/resources/assets/wirelesslogistics/guides/wirelesslogistics/guide/*.png |

## Modrinth

| Field | Value |
|-------|-------|
| Project type | Mod |
| Categories | Technology, Storage, Transportation, Utility |
| Client side / Server side | Required / Required |
| Dependencies (per version) | Kotlin for Forge: required; Mekanism, Applied Energistics 2, Refined Storage, Create, Draconic Evolution, CC: Tweaked, Jade, JEI, GuideME: optional |

After creating it, put the project ID (Settings → General, "Project ID") into the GitHub secret `MODRINTH_ID`,
and a personal access token with the *Create versions* scope into `MODRINTH_TOKEN`. Modrinth reviews a project
only after it has a version: the first release from the workflow uploads it, then press *Submit for review*.

## CurseForge

| Field | Value |
|-------|-------|
| Game / Class | Minecraft / Mods |
| Main category | Technology |
| Additional categories | Energy, Fluid, and Item Transport; Storage; Automation; Utility & QoL |
| Relations (per file) | Kotlin for Forge: required dependency; the integrations: optional dependencies |

After creating it, put the project ID (shown on the project page under *About Project*) into the GitHub secret
`CURSEFORGE_ID`, and an API token (Account → API tokens) into `CURSEFORGE_TOKEN`. CurseForge reviews the project
and its first file before they are public.

## Project IDs

- Modrinth: `1quvaCig` (secret `MODRINTH_ID`)
- CurseForge: `1872219` (secret `CURSEFORGE_ID`)

## Releasing

Raising `mod_version` in `gradle.properties` and pushing to `main` makes the release workflow build the jar and
upload it to GitHub, Modrinth and CurseForge with the notes of that version from CHANGELOG.md.

If an upload fails, run the Release workflow by hand on `main` with *republish* on and only the platforms that
are still missing: the version is built again and the existing tag is kept.
