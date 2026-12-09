# Follow-ups to #1004

- [ ] A. Multi-select returns: explicit select mode entered from the layer menu (long-press is reorder/trash/menu), tap toggles while selecting, Done exits. Tests in app.
- [ ] B. Growth for layers with wetness / impasto / height state: resize all per-pixel buffers with the bitmap (atomic), stop blocking in `layerGrowthTarget`. Pure helpers + tests in feature:editor.
- [ ] C. Sparse tile store, phase 1-2 only: pure `TileStore` in core/engine commonMain, dense-oracle tests, tile-aware coverage planner. No consumers yet. Later phases (facade, windowed GPU stroke, co-op op, Rust engine) stay open.

Gradle cannot run locally; CI is the only verification.
