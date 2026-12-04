export type ArmPose={shoulder:number;elbow:number;wrist:number;lean:number;x:number;y:number;heading:number};
export function swordArmPose(out:ArmPose,aim:number,age:number,phase:number,facing:number,windup:number,active:number,recovery:number):ArmPose;
export function injectionArmPose(out:ArmPose,progress:number):ArmPose;
