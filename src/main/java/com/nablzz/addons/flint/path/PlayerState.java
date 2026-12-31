package com.nablzz.addons.flint.path;

/**
 * What the steering sees each tick.
 *
 * @param feet      position of the feet
 * @param vx        horizontal speed, blocks per tick
 * @param yaw       where the camera points now, Minecraft degrees (0 = +z, 90 = -x)
 * @param collided  pushed against something sideways last tick
 * @param walkSpeed movement speed attribute; 0.1 is the vanilla default, 0.2 is SkyBlock speed 200
 */
public record PlayerState(Point feet, double vx, double vy, double vz, float yaw, boolean onGround, boolean collided,
                          boolean inFluid, double walkSpeed) {}
