import type { ViewFrame } from './types';

export interface CameraTarget { x: number; y: number }
export function primaryCameraTarget(frame: ViewFrame, target: CameraTarget): void;
export function timurCameraTarget(frame: ViewFrame, target: CameraTarget): void;
export function mentorCameraTarget(frame: ViewFrame, target: CameraTarget): void;
