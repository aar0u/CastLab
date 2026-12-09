import assert from 'node:assert/strict';
import test from 'node:test';
import type {Asset} from 'expo-media-library';
import {loadAlbumQueue} from '../src/DLNACast/utils/albumQueue';
import reducer, {clearCast, setCurrentAsset, setPlaylist, startAlbum} from '../src/store/slice/castSlice';

const item = (id: string): Asset => ({id, filename: `${id}.jpg`} as Asset);

test('loads every page, skips duplicates, and applies filename order', async () => {
    const cursors: string[] = [];
    const result = await loadAlbumQueue(
        [item('10')], 'a', true,
        async cursor => {
            cursors.push(cursor);
            return cursor === 'a'
                ? {assets: [item('10'), item('2')], endCursor: 'b', hasNextPage: true}
                : {assets: [item('1')], endCursor: 'c', hasNextPage: false};
        },
        true, () => true,
    );
    assert.deepEqual(cursors, ['a', 'b']);
    assert.deepEqual(result?.map(asset => asset.id), ['1', '2', '10']);
});

test('ignores an obsolete request and rejects a stuck cursor', async () => {
    const stale = await loadAlbumQueue([], 'a', true, async () => ({
        assets: [item('1')], endCursor: 'b', hasNextPage: false,
    }), undefined, () => false);
    assert.equal(stale, null);
    await assert.rejects(loadAlbumQueue([], 'a', true, async () => ({
        assets: [], endCursor: 'a', hasNextPage: true,
    }), undefined, () => true), /cursor did not advance/);
});

test('starting an album replaces a cleared or playlist queue and selects the requested item', () => {
    const assets = [item('1'), item('2'), item('3')];
    let state = reducer(undefined, setCurrentAsset(item('old')));
    state = reducer(state, clearCast());
    state = reducer(state, startAlbum({assets, selectedId: '2'}));
    assert.deepEqual(state.assets.map(asset => asset.id), ['1', '2', '3']);
    assert.equal(state.currentIndex, 1);
    assert.equal(state.currentAsset?.id, '2');
    state = reducer(state, setPlaylist({playlist: {assets} as never, assets}));
    state = reducer(state, startAlbum({assets, selectedId: '3'}));
    assert.equal(state.currentIndex, 2);
    assert.equal(state.isPlaylistMode, false);
    assert.equal(state.currentPlaylist, null);
    assert.deepEqual(reducer(state, startAlbum({assets, selectedId: 'missing'})), state);
});
