import {Buffer} from 'buffer';
import {moveFile, read, unlink} from '@dr.pogodin/react-native-fs';
import {manipulateAsync, SaveFormat} from 'expo-image-manipulator';
import {LogService} from './LogService';

// Receivers ignore the EXIF flag, the staged copy is rotated instead
export async function uprightJpeg(path: string): Promise<void> {
    const name = path.split('/').pop();
    let orientation: number;
    try {
        orientation = await exifOrientation(path);
    } catch (e) {
        LogService.warn('Cast', `EXIF read failed for ${name}: ${(e as Error).message}`);
        return;
    }
    if (orientation <= 1) return;

    try {
        const rotated = await manipulateAsync(`file://${path}`, [], {compress: 0.92, format: SaveFormat.JPEG});
        await unlink(path);
        await moveFile(rotated.uri.replace('file://', ''), path);
        LogService.info('Cast', `Rotated ${name}, orientation ${orientation}`);
    } catch (e) {
        LogService.warn('Cast', `Rotation failed for ${name}: ${(e as Error).message}`);
    }
}

// Walks the JPEG segments to the EXIF one
async function exifOrientation(path: string): Promise<number> {
    const head = Buffer.from(await read(path, 65536, 0, 'base64'), 'base64');
    if (head.readUInt16BE(0) !== 0xFFD8) return 1;

    let pos = 2;
    while (pos + 4 <= head.length && head[pos] === 0xFF) {
        const marker = head[pos + 1];
        const size = head.readUInt16BE(pos + 2);
        if (marker === 0xE1 && head.toString('ascii', pos + 4, pos + 10) === 'Exif\0\0') {
            return orientationTag(head.slice(pos + 10, pos + 2 + size));
        }
        if (marker === 0xDA) break;
        pos += 2 + size;
    }
    return 1;
}

// EXIF is a TIFF, byte order then the first directory offset
function orientationTag(tiff: Buffer): number {
    const little = tiff.toString('ascii', 0, 2) === 'II';
    const u16 = little ? tiff.readUInt16LE.bind(tiff) : tiff.readUInt16BE.bind(tiff);
    const u32 = little ? tiff.readUInt32LE.bind(tiff) : tiff.readUInt32BE.bind(tiff);

    const first = u32(4);
    const count = u16(first);
    for (let i = 0; i < count; i++) {
        const entry = first + 2 + i * 12;
        if (entry + 12 > tiff.length) break;
        if (u16(entry) === 0x0112) return u16(entry + 8);
    }
    return 1;
}
