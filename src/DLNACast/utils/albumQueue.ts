export async function loadAlbumQueue<T extends {id: string; filename: string}>(
    initial: T[],
    cursor: string | undefined,
    hasMore: boolean,
    fetchPage: (cursor: string) => Promise<{assets: T[]; endCursor: string; hasNextPage: boolean}>,
    filenameAscending: boolean | undefined,
    isCurrent: () => boolean,
): Promise<T[] | null> {
    const assets = [...initial];
    const ids = new Set(assets.map(item => item.id));
    while (hasMore) {
        if (!cursor) throw new Error('Missing album page cursor');
        const page = await fetchPage(cursor);
        if (!isCurrent()) return null;
        for (const item of page.assets) {
            if (!ids.has(item.id)) {
                ids.add(item.id);
                assets.push(item);
            }
        }
        if (page.hasNextPage && (!page.endCursor || page.endCursor === cursor)) {
            throw new Error('Album page cursor did not advance');
        }
        cursor = page.endCursor;
        hasMore = page.hasNextPage;
    }
    if (!isCurrent()) return null;
    if (filenameAscending !== undefined) {
        assets.sort((a, b) => {
            const comparison = (a.filename || '').localeCompare(b.filename || '', undefined, {numeric: true});
            return filenameAscending ? comparison : -comparison;
        });
    }
    return assets;
}
