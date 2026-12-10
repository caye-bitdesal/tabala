# Paging

Use when a list can grow beyond one API page (members, events, inventory movements).

- Page with the API's own parameters (`page` / `limit` or cursor, as the spec defines); never load
  unbounded lists.
- The repository owns paging details; the ViewModel exposes items, `isLoadingMore` and `endReached`
  in its `*UiState` (or `Flow<PagingData<T>>` if AndroidX Paging is added with multiplatform support
  for every target in use — check before adding it).
- Trigger the next page from the UI when the last visible item approaches the end of a `LazyColumn`.
- Handle refresh, append, error and empty states explicitly in the UI.
- Tests: fake repository with controlled pages; Turbine for derived flows.
