# Glass Estate — Game Design Document
**Mobile Touch-Controlled Vertical Slice**  
**Target Platform:** Mobile (landscape, touch controls)  
**Engine Context:** Three.js / Babylon.js browser or packaged mobile web/hybrid  

---

## 1. High Concept
A tense, atmospheric first-person shooter set inside a chain of ever-larger underground glass mansions linked by tunnels. The player fights escalating small groups of security drones while the structure around them degrades through realistic glass fracture and water ingress. Weightly gunplay, physical glass breaking, and rising floodwater define every encounter. The goal is to reach a private medical vault; every shot and every breach makes the remaining path less stable.

## 2. Story and Goal
A vanished billionaire commissioned a sequence of fully glass mansions buried underground, connected by tunnels, so guests could move between residences without surfacing. Each mansion is larger and more extravagant than the last. The final mansion contains his private medical vault holding a matched organ set and genomic activation key.

The player has been hired to retrieve the organs and key for a dying patient with limited time. The estate’s security drones still run their original protocols and treat glass damage, gunfire, and outer-wall breaches as hostile acts.

**Primary Goal:** Reach the vault, secure the package, and extract.  
**Failure State:** Accumulated structural damage and flooding render the path impassable.

Props and layout make the mansion identity obvious: glass furniture silhouettes, practical light strips, abandoned luxury objects, sculptural elements, and viewing walls.

## 3. Spatial Design
- **Tunnels:** Narrower glass corridors with standard-strength panels. Service props and lighting. Easier to shatter. Used for movement and isolating fights.
- **Mansions:** Large, fully glass chambers of increasing size and opulence. Stronger structural glass. Outer viewing walls are the toughest. Clear residential props establish each space as a mansion.
- The complex is a linear-but-branching sequence of tunnels linking progressively larger mansions.

## 4. Core Gameplay Loop
Enter a tunnel or mansion → engage 1–3 drones → use gunfire and deliberate glass breaks to control space and position → manage rising water if outer walls are breached → reach the next section.  
Clearing a major mansion grants an upgrade and raises the alert state for the next area. Early extraction is possible after certain points.

## 5. Player Character
- **Perspective:** First-person (hands + weapon visible).
- **Movement:** Walk, sprint (stamina-based via joystick magnitude or toggle), crouch (toggle), short jump, auto-vault on low debris.
- **Health:** 100–120 HP, no regeneration. Damage from drones, falls (>4 m), drowning, and heavy debris.
- **Actions:** Fire, aim down sights, reload, melee bash, contextual interact/place stabilizer.
- Low-health feedback includes heartbeat audio and light visor-crack overlay.

## 6. Mobile Touch Controls
**Landscape orientation (locked for slice).** Right-handed default layout (mirror option available).

- **Left side:** Dynamic floating virtual joystick for movement (full deflection = sprint).
- **Right side:** Touch-drag to look/aim. Large persistent Fire button (lower right). Separate ADS button or gesture. Additional reachable buttons for Jump, Crouch, Reload, Melee, and Interact/Stabilizer.
- **Quality-of-life:** Mild aim assist (adjustable), auto-vault, haptic feedback on fire/shatter/damage (where supported), joystick and button scale options, sensitivity sliders.
- All targets meet minimum touch size. Safe-area compliant for notched devices.

## 7. Camera
- First-person with adjustable FOV and look sensitivity.
- Stable by default (reduced head-bob). Optional light recentering.
- Waterline refraction and slight distortion when submerged to chest height.
- Camera collision handling to avoid clipping intact glass.

## 8. HUD
Minimal and thumb-friendly.
- Ammo count and health bar (inset from corners).
- Central crosshair (dynamic optional).
- Short objective text on mansion entry.
- Directional damage indicator.
- Contextual breach warning (edge pulse) and low-health / water vignettes.
- Virtual controls have pressed states and transparency options.
- No minimap in the vertical slice.

## 9. Gun Mechanics
- Single starting weapon (compact rifle or heavy pistol) with clear tracers, impact effects, recoil, and reload.
- ADS available.
- Concentrated fire or melee can crack and shatter interior glass; outer walls require more damage.
- Distinct hit feedback on glass, drones, and water.
- Limited ammunition encourages precision and environmental play.
- Upgrades can improve capacity, handling, or breach effectiveness.

## 10. Realistic Glass Breaking
- Panels progress through Intact → Cracked → Fractured → Shattered states.
- Bullet impacts create localized radial cracks that propagate by force and thickness.
- Full shatters spawn physics-driven shards (pooled, with mass and bounce). Thick mansion glass produces larger pieces; tunnel glass produces more smaller shards.
- Outer walls are significantly tougher. Their failure immediately allows water entry.
- Persistent openings and debris affect pathing, line of sight, and movement.
- Tightly synced audio: crack onset, fracture ticks, weighty shatter with reverb, debris clatter.

## 11. Water Physics
- Outer-wall breach starts visible water inflow with current.
- Water rises in the affected mansion and can spill into connected tunnels.
- Player and drones are slowed by depth; deep water impedes aiming and can drown the player (head submerged >8 seconds).
- Interacts with debris (pushes shards, splashes, ripples).
- Gunfire and movement produce appropriate water feedback.
- High water permanently cuts routes. Water persists across the run.

## 12. Enemies
Fully modeled, textured, PBR security drones with articulated parts, sensors, weathering, and estate detailing.

- Appear in small groups only (1v1 → 1v2 → 1v3).
- Path on intact surfaces, investigate sounds, close or hold angles.
- Affected by water (slowed, short-circuit risk) and broken floors (can fall).

**Animation coverage:**
- Full locomotion (idle, walk, jog, strafe, turn, elevation changes).
- Combat (aim, fire, stagger, suppress).
- Environmental reactions (footing correction on cracks, wading, bracing against current).
- Extensive context-sensitive deaths (8–10+ variants): directional bullet impacts, falls through glass, debris crush/pin, water short-circuit and sink, combined failures.
- Ragdoll or active-ragdoll blend with persistent bodies that interact with shards and water flow.

## 13. Audio
**Sound Effects (spatial, realistic):**
- Layered glass crack, fracture, and shatter (different by thickness) with debris.
- Water inflow, lapping, footsteps drag, splashes, and gun impacts.
- Punchy grounded gunshots, mechanical actions, and material-specific impacts.
- Drone servos, alerts, movement, and unique death/power-down sounds.
- Environmental creaks, distant water, faint residual mansion systems.

**Music:**
Low, tense, atmospheric. Slow-evolving drones and sparse textures conveying cold luxury and isolation. Subtle dynamic layers for combat and increasing structural/water stress. No heroic melody.

## 14. Progression and Meta
- Clearing major mansions grants permanent upgrades (weapon improvement, breach tools, mobility, disruptors, etc.).
- Upgrades increase subsequent difficulty (earlier larger groups, higher water risk, tougher response).
- Typically three single-use stabilizers/sealant charges per run for bridging gaps, reinforcing panels, or slowing inflow. Skilled play can succeed with fewer.
- Light meta persistence between runs (occasional pre-damaged panels or slightly elevated starting water).

## 15. Vertical Slice Content
- Start tunnel + three mansions of increasing size + connecting tunnels + vault interact.
- Encounters: 1 drone → 2 drones → 3 drones.
- Full glass fracture, water system, one weapon, one fully animated drone archetype, three stabilizers, one upgrade on completion.
- Complete touch controls, HUD, audio, and mobile performance targets.
- Checkpoints at mansion entries. Early extract option after second mansion.
- Target playtime: 8–12 minutes careful clear.

## 16. Art Direction
- Intact areas: cool blue-green glass, warm-white practical lighting, champagne/brushed-metal prop accents.
- Damaged/flooded areas: higher contrast, mineral staining, teal water with caustics, reduced practical lights.
- Strong glass specular and crack lighting. Readability of enemies and openings prioritized.
- Props use distinct silhouettes for instant mansion recognition.

## 17. Onboarding
Environmental and minimal. Pre-cracked panel in opening tunnel demonstrates shattering and yields a stabilizer. First drone is visible and non-aggressive until provoked. One brief contextual audio/visual cue on first outer-wall damage. Ghosted control hints only for the first moments.

## 18. Win / Lose Presentation
- Vault success: short interaction animation, confirmation, upgrade card, extract.
- Death or path lost: fade on damaged/flooded view, clear message, restart from checkpoint or abandon.
- Run summary recorded for meta (progress, breaches, stabilizers used).

## 19. Performance Budgets (Mobile)
- Target stable 30 fps (or 60 with dynamic scaling) on mid-range devices from recent years.
- ≤150 draw calls in largest scene; max 3 simultaneous animated drones.
- Shard pool 40–50 active pieces.
- Simplified water shader under load. ≤24–32 audio voices.
- Aggressive culling, LOD, and texture management.

## 20. Accessibility
- Subtitles for meaningful audio cues.
- Adjustable camera bob, look sensitivity, joystick/button scale, aim-assist strength.
- Colorblind-safe damage indicators (shape + position).
- One-handed layout mirror option.
- Crouch toggle preference.

## 21. Technical Notes
- Instanced glass panels with shader-driven crack masks.
- Pooled physics shards.
- Water as rising volume/plane with ripple and refraction shaders tied to breach events.
- Spatial audio via Web Audio API.
- Skeletal animation with state machines, additive hit reactions, and ragdoll death blends.
- Fixed timestep for water, debris, and pathing simulation.
- Touch input abstraction supporting both virtual controls and future gamepad.

---

**End of Document**  
This document consolidates the full vertical-slice design for Glass Estate as a mobile touch-controlled experience centered on realistic glass destruction, water physics, detailed animated drones, atmospheric audio, and progressive mansion-tunnel combat.
