const ux=-10, uy=34, fx=3, fy=26;
/** Local joint pose, mirrored by the complete rig. Reuse out on the render path. */
export function swordArmPose(out, aim, age, phase, facing, windup, active, recovery) {
  const progress=Math.max(0,Math.min(1,(age-windup)/active));
  const guard=-Math.PI/2+facing*.2, backswing=aim-1.25, follow=aim+1.25;
  let heading=guard;
  if(phase===1||phase===2)heading=-Math.PI/2+facing*.55;
  if(phase===3)heading=age<windup?guard+Math.atan2(Math.sin(backswing-guard),Math.cos(backswing-guard))*Math.max(0,age/windup)
    :age<=windup+active?aim-1.25+progress*2.5
    :follow+Math.atan2(Math.sin(guard-follow),Math.cos(guard-follow))*Math.min(1,(age-windup-active)/recovery);
  const local=Math.atan2(Math.sin(heading),Math.cos(heading)*facing);
  out.lean=phase===3?-.055*Math.cos(progress*Math.PI):-.025;
  out.elbow=-.65-.22*Math.sin(progress*Math.PI);
  const vx=ux+Math.cos(out.elbow)*fx-Math.sin(out.elbow)*fy;
  const vy=uy+Math.sin(out.elbow)*fx+Math.cos(out.elbow)*fy;
  out.shoulder=local-out.lean+.75-Math.atan2(vy,vx);
  out.wrist=local-out.lean-out.shoulder-out.elbow+Math.PI/2;
  const hx=-40+Math.cos(out.shoulder)*vx-Math.sin(out.shoulder)*vy;
  const hy=-72+Math.sin(out.shoulder)*vx+Math.cos(out.shoulder)*vy;
  out.x=Math.cos(out.lean)*hx-Math.sin(out.lean)*hy;
  out.y=48+Math.sin(out.lean)*hx+Math.cos(out.lean)*hy;
  out.heading=heading;
  return out;
}
/** Two-link IK keeps the syringe in the supplied hand while the elbow folds toward the chest. */
export function injectionArmPose(out, progress) {
  const t=Math.max(0,Math.min(1,(progress-.27)/.17)),lift=t*t*(3-2*t);
  const x=133+(158-133)*lift,y=186+(151-186)*lift,dx=x-140,dy=y-126;
  const upper=Math.hypot(ux,uy),fore=Math.hypot(fx,fy);
  const bend=-Math.acos(Math.max(-1,Math.min(1,(dx*dx+dy*dy-upper*upper-fore*fore)/(2*upper*fore))));
  const direction=Math.atan2(dy,dx)-Math.atan2(fore*Math.sin(bend),upper+fore*Math.cos(bend));
  out.shoulder=direction-Math.atan2(uy,ux);
  out.elbow=bend+Math.atan2(uy,ux)-Math.atan2(fy,fx);
  out.wrist=Math.atan2(142-y,176-x)-out.shoulder-out.elbow+Math.PI/2;
  out.x=x;out.y=y;out.lean=0;out.heading=0;return out;
}
