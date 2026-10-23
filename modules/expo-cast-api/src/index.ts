import { type EventSubscription } from 'expo-modules-core';
import ExpoCastApi from './ExpoCastApi';

export interface CastRequestItem {
    uri: string;
    name: string;
    mimeType: string;
    title: string;
}

export interface CastCommand {
    command: 'play' | 'pause' | 'seek' | 'setVolume' | 'mute' | 'disconnect'
        | 'startDiscovery' | 'stopDiscovery' | 'connect';
    value?: number | boolean | string | null;
}

/**
 * The bound service has no view on the JavaScript state
 */
export function publishState(
    connected: boolean,
    deviceName: string,
    media: string,
    state: string
): void {
    ExpoCastApi.publishState(connected, deviceName, media, state);
}

export function publishDevices(devices: string): void {
    ExpoCastApi.publishDevices(devices);
}

export type RelayResult = 'relayed' | 'owner-lost' | 'not-owned';

/**
 * Hands a notification button to the app driving the session
 */
export function relayCommand(command: 'next' | 'previous'): RelayResult {
    return ExpoCastApi.relayCommand(command);
}

export function addCastRequestListener(
    listener: (payload: { items: CastRequestItem[] }) => void
): EventSubscription {
    return ExpoCastApi.addListener('onCastRequest', listener);
}

export function addCommandListener(listener: (command: CastCommand) => void): EventSubscription {
    return ExpoCastApi.addListener('onCastCommand', listener);
}
