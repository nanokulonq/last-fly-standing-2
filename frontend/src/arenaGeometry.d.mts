export const ARENA_WIDTH: number, ARENA_HEIGHT: number;
export const CENTER_X: number, CENTER_Y: number;
export const VIEW_WIDTH: number, VIEW_HEIGHT: number;
export const CAMERA_PAN_SECONDS: number;
export const CAMERA_FOLLOW_SECONDS: number;
export interface CameraCue {
  key: string; age: number; duration: number; x: number; y: number; hold: boolean;
}
export function cursorWorldX(clientX: number, rect: { left: number; width: number }, cameraX: number): number;
export function cursorWorldY(clientY: number, rect: { top: number; height: number }, cameraY: number): number;
export class ArenaCamera {
  x: number; y: number; scene: string; fromX: number; fromY: number;
  reset(x?: number, y?: number): void;
  update(playerX: number, playerY: number, cue: CameraCue | null, elapsedSeconds: number): void;
}
