export type DeviceProtocol = 'dlna' | 'fcast' | 'external-display';

/**
 * Media kinds a renderer accepts
 */
export interface MediaSupport {
    audio: boolean;
    video: boolean;
    image: boolean;
}

export interface Device {
    id: string;
    name: string;
    location: string;
    ip: string;
    port: number;
    services: Record<string, string>;
    manufacturer?: string;
    modelName?: string;
    capabilities?: string[];
    mediaSupport?: MediaSupport;
    iconUrl?: string; // Single icon URL for display
    protocol: DeviceProtocol; // Protocol used by this device
    manual?: boolean; // Added by hand
}

export interface DeviceCapabilities {
    canPlay: boolean;
    canPause: boolean;
    canSeek: boolean;
    canSetVolume: boolean;
    canMute: boolean;
    supportedFormats: string[];
}

export enum DeviceConnectionState {
    DISCONNECTED = 'disconnected',
    CONNECTING = 'connecting',
    CONNECTED = 'connected',
    ERROR = 'error'
}

export enum DeviceType {
    MEDIA_RENDERER = 'MediaRenderer',
    MEDIA_SERVER = 'MediaServer',
    UNKNOWN = 'Unknown'
}