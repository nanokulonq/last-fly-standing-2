import { Container, Graphics, Sprite, type Texture } from 'pixi.js';
import { injectionArmPose, swordArmPose, type ArmPose } from './vladArmPose.mjs';

/** Shoulder → elbow → wrist → prop. Both supplied sleeve crops share their original artwork. */
export class VladArm extends Container {
  private readonly upper=this.addChild(new Container());
  private readonly fore:Container;private readonly sword:Sprite;
  private readonly syringe:Container;private readonly plunger:Graphics;
  readonly pose:ArmPose={shoulder:0,elbow:0,wrist:0,lean:0,x:0,y:0,heading:0};
  constructor(upper:Texture,fore:Texture,sword:Texture){
    super();this.upper.pivot.set(140,126);this.upper.position.set(140,126);this.upper.addChild(new Sprite(upper));
    this.upper.addChild(new Graphics().circle(130,160,7).fill(0x944139));
    this.fore=this.upper.addChild(new Container());this.fore.pivot.set(130,160);this.fore.position.set(130,160);
    // The prop sits behind the fingers, with its grip anchored at the hand center.
    this.sword=this.fore.addChild(new Sprite(sword));this.sword.anchor.set(.5,388/448);this.sword.position.set(133,186);
    this.syringe=this.fore.addChild(new Container());this.syringe.position.set(133,186);
    this.syringe.addChild(new Graphics().moveTo(0,-35).lineTo(0,-21).stroke({color:0xe9f9ff,width:1.6})
      .rect(-4,-21,8,27).fill(0xe4f6fb).stroke({color:0x274448,width:1.5}).rect(-2,-18,4,19).fill(0x7bdc58)
      .moveTo(-7,7).lineTo(7,7).stroke({color:0xb4dae7,width:2}));
    this.plunger=this.syringe.addChild(new Graphics().rect(-1,7,2,13).fill(0xb4dae7).rect(-6,19,12,3).fill(0xe4f6fb));
    this.fore.addChild(new Sprite(fore));
  }
  private apply(){this.upper.rotation=this.pose.shoulder;this.fore.rotation=this.pose.elbow;}
  weapon(aim:number,age:number,phase:number,facing:number,windup:number,active:number,recovery:number,reach:number,rigScale:number){
    swordArmPose(this.pose,aim,age,phase,facing,windup,active,recovery);this.apply();
    this.sword.visible=true;this.syringe.visible=false;this.sword.rotation=this.pose.wrist;this.sword.scale.set(reach/(381*rigScale));this.sword.alpha=1;
    return this.pose;
  }
  inject(progress:number){
    injectionArmPose(this.pose,progress);this.apply();this.sword.visible=false;this.syringe.visible=true;
    this.syringe.rotation=this.pose.wrist;this.plunger.y=-8*Math.max(0,Math.min(1,(progress-.47)/.13));
  }
  reveal(alpha:number){this.sword.alpha=alpha;}
}
