package dev.sprintbridge.client;

import dev.sprintbridge.core.ClickCadence;
import dev.sprintbridge.core.FlatLine;
import dev.sprintbridge.core.TurnPath;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** Fit one stroke to the future visible faces, without modifying the world or player. */
final class FlatStrokePlanner {
    private static final int STEP = TurnPath.SAMPLES_PER_TICK;
    private static final int HORIZON = 7;
    private static final float[] BIASES = {-0.85f, -0.60f, -0.35f, 0, 0.35f, 0.60f, 0.85f};
    private record Window(float low, float high) {
        double margin(float angle) {
            return Math.min(angle-low, high-angle) / Math.max(0.03, high-low);
        }
    }

    static FlatLine plan(ClientPlayerEntity player, BridgeAim aim, long start, long firstMove, float endYaw, double bow, int first, ClickCadence clicks, boolean classicOpening) {
        return plan(player, aim, start, firstMove, endYaw, bow, first, clicks, classicOpening, 4, false);
    }

    static FlatLine plan(ClientPlayerEntity player, BridgeAim aim, long start, long firstMove, float endYaw,
                         double bow, int first, ClickCadence clicks, boolean classicOpening, int blocks,
                         boolean fastOpening) {
        FlatLine guide = blocks == 5 ? planStroke(player, aim, start, firstMove, endYaw, bow, first,
                clicks.copy(), classicOpening, blocks, fastOpening, null) : null;
        return planStroke(player, aim, start, firstMove, endYaw, bow, first, clicks, classicOpening,
                blocks, fastOpening, guide);
    }

    private static FlatLine planStroke(ClientPlayerEntity player, BridgeAim aim, long start, long firstMove,
                         float endYaw, double bow, int first, ClickCadence clicks, boolean classicOpening,
                         int blocks, boolean fastOpening, FlatLine guide) {
        float initial = player.getPitch(), yaw = player.getYaw();
        boolean partialOpening = first == 0 && OpeningLedge.partial(player.getEntityWorld(), player, aim.ledge());
        FlatLine.Arc arc = new FlatLine.Arc(yaw, initial, endYaw, bow, blocks == 5);
        Window[][] faces = new Window[blocks][HORIZON+1];
        Vec3d eye = player.getEyePos(), initialEye = eye, velocity = player.getVelocity();
        double feet = player.getY(), floor = aim.ledge().getY()+1;
        Vec3d outward = aim.outward().getDoubleVector();
        Vec3d penultimateEdge = Vec3d.ofCenter(aim.flatFace(blocks - 1).anchor()).add(outward.multiply(0.5));
        int[] supportNeeded = new int[HORIZON+1];
        int landingTick = HORIZON;
        boolean grounded = player.isOnGround();
        for (int tick=1; tick<=HORIZON; tick++) {
            // S accelerates toward the row during the entire stroke.
            float predictedYaw = arc.yaw(Math.min(87, initial + 8*tick));
            if (guide != null) {
                long movement = firstMove + (long)(tick - 1) * STEP;
                long pose = SprintBridge.queueNextTickSelected() ? guide.queuedSample(movement, Long.MAX_VALUE) : movement;
                predictedYaw = guide.yaw(guide.pitch(pose));
            }
            Vec3d forward = player.getRotationVector(0, predictedYaw).negate();
            Vec3d move = velocity.add(forward.multiply(grounded ? 0.098 : 0.0196));
            // Vertical collision uses the footprint before horizontal movement. Until the
            // last click succeeds, the penultimate block is the end of the available floor.
            boolean supported = eye.subtract(penultimateEdge).dotProduct(outward) < player.getWidth() / 2;
            supportNeeded[tick] = supportNeeded[tick-1];
            if (move.y <= 0 && feet + move.y <= floor) {
                landingTick = Math.min(landingTick, tick);
                // Vertical collision uses the footprint before this move. The predicted
                // floor exists only if a matching row block has already been placed.
                double rear = eye.subtract(penultimateEdge).dotProduct(outward) + (blocks - 1) - player.getWidth()/2;
                supportNeeded[tick] = Math.max(supportNeeded[tick], (int)Math.floor(rear + 0.025) + 1);
            }
            double newFeet = supported ? Math.max(floor, feet + move.y) : feet + move.y;
            eye = eye.add(move.x, newFeet-feet, move.z);
            boolean lands = supported && newFeet <= floor && move.y <= 0;
            velocity = new Vec3d(move.x*(grounded ? 0.546 : 0.91), ((lands ? 0 : move.y)-0.08)*0.98, move.z*(grounded ? 0.546 : 0.91));
            grounded = lands;
            feet = newFeet;
            Box body = player.getBoundingBox().offset(eye.subtract(initialEye));
            for (int i=first; i<blocks; i++) {
                var face = aim.flatFace(i);
                if (!body.intersects(new Box(face.destination()))
                        && !(partialOpening && i == blocks - 1 && tick > landingTick)) {
                    double minimumDistance = .015;
                    if (i == blocks - 1) {
                        if (partialOpening && tick == landingTick) minimumDistance = .004;
                        else if (first == 0 && blocks != 5 && (partialOpening || fastOpening
                                || !SprintBridge.queueNextTickSelected())) minimumDistance = .14;
                    }
                    faces[i][tick] = window(player, eye, face, arc, i == 0, partialOpening && i == 0, minimumDistance);
                }
            }
        }

        if (blocks == 4 && !fastOpening && (first > 0 || !partialOpening && (classicOpening || SprintBridge.queueNextTickSelected()))) {
            FlatLine early = beforeRebound(arc, initial, faces, supportNeeded, landingTick, start, firstMove, first, clicks);
            if (early != null) return early;
        }
        if (blocks == 5 || fastOpening) {
            FlatLine beforeLanding = spacedOpening(arc, initial, faces, supportNeeded, landingTick, start, firstMove, clicks, fastOpening, landingTick - 1);
            if (beforeLanding != null) return beforeLanding;
            return spacedOpening(arc, initial, faces, supportNeeded, landingTick, start, firstMove, clicks, fastOpening, landingTick);
        }
        if (first == 0 && !classicOpening) {
            FlatLine opening = latestOpening(arc, initial, faces, supportNeeded, landingTick, start, firstMove, clicks, partialOpening);
            if (opening != null) return opening;
        }
        if (classicOpening) {
            for (long offset = (long)(landingTick - 3) * STEP; offset > 0; offset -= STEP / 2) {
                FlatLine line = fitStroke(arc, initial, faces, start + offset, firstMove, first, clicks, offset, supportNeeded);
                if (line != null) {
                    clicks.shift(offset);
                    return line;
                }
            }
        }
        return fitStroke(arc, initial, faces, start, firstMove, first, clicks, 0, null);
    }

    private static FlatLine beforeRebound(FlatLine.Arc arc, float pitch, Window[][] faces, int[] support, int landingTick,
                                          long start, long firstMove, int first, ClickCadence clicks) {
        int remaining = faces.length - first;
        // Finish early enough to carry the stroke into the return. Prefer the latest
        // first contact that still leaves one real movement between successive faces.
        for (int deadline = Math.max(1, landingTick - 2); deadline <= landingTick; deadline++) {
            for (int skip = 3; skip >= 0; skip--) {
                long[] times = new long[remaining + 1];
                float[] pitches = new float[remaining + 1];
                times[0] = start;
                pitches[0] = pitch;
                int placed = 0;
                int previousTick = -1;
                for (int slot = skip; slot < 15 && placed < remaining; slot++) {
                    long at = clicks.contact(slot);
                    int tick = contactTick(at, firstMove);
                    if (tick > deadline) break;
                    if (tick <= previousTick || at <= times[placed]) continue;
                    int index = first + placed;
                    Window window = faces[index][tick];
                    if (window == null || support[tick] > index) continue;
                    float midpoint = (window.low + window.high) * 0.5f;
                    if (midpoint <= pitches[placed] + 0.015f) continue;
                    previousTick = tick;
                    placed++;
                    times[placed] = at;
                    pitches[placed] = midpoint;
                }
                if (placed == remaining) {
                    // Reserve the opening's raised sight until the downward approach
                    // actually needs to start. Planning the contacts can happen earlier.
                    if (first == 0) times[0] = openingStrokeStart(start, times[1]);
                    for (int i = 0; i < skip; i++) clicks.consume();
                    return new FlatLine(arc, times, pitches, first == 0);
                }
            }
        }
        return null;
    }

    private static FlatLine fitStroke(FlatLine.Arc arc, float initial, Window[][] faces, long start, long firstMove,
                                      int first, ClickCadence clicks, long offset, int[] supportNeeded) {
        FlatLine best = null;
        double bestScore = -Double.MAX_VALUE;
        for (int tick=faces.length-first; tick<=HORIZON; tick++) {
            Window last = faces[faces.length-1][tick];
            if (last == null) continue;
            for (float fraction : new float[]{0.25f, 0.5f, 0.75f}) {
                float end = last.low + (last.high-last.low)*fraction;
                if (end <= initial) continue;
                int base = (int)(firstMove-start) + (tick-1)*STEP;
                for (int shift=-STEP; shift<=STEP; shift+=STEP/5) {
                    int length = Math.max(STEP, base+shift);
                    for (float bias : BIASES) {
                        var line = new FlatLine(start,length,arc,initial,end,bias);
                        double score = score(line,faces,firstMove,first,clicks,offset,supportNeeded) - 0.04*tick;
                        if (score > bestScore) { best = line; bestScore = score; }
                    }
                }
            }
        }
        return best;
    }

    private static FlatLine latestOpening(FlatLine.Arc arc, float initial, Window[][] faces, int[] supportNeeded,
                                          int landingTick, long start, long firstMove, ClickCadence clicks, boolean partialOpening) {
        for (int delay = landingTick - 1; delay >= 0; delay--) {
            long shift = (long)delay * STEP;
            long[] times = new long[faces.length + 1];
            float[] pitches = new float[faces.length + 1];
            pitches[0] = initial;
            int firstContact = 0;
            int placed = 0;
            for (int i = 0; i < 16 && placed < faces.length; i++) {
                long at = clicks.contact(i) + shift;
                int tick = (int)Math.ceil((at - firstMove) / (double)STEP);
                if (tick < 1) continue;
                if (tick > Math.min(HORIZON, landingTick + 1) || supportNeeded[tick] > placed) break;
                Window face = faces[placed][tick];
                if (face == null) continue;
                if (placed == 0) {
                    times[0] = openingStrokeStart(start, at);
                    firstContact = i;
                }
                float pitch = Math.max((face.low + face.high) / 2, pitches[placed] + 0.02f);
                if (face.margin(pitch) < 0.16 || at <= times[placed]) continue;
                placed++;
                times[placed] = at;
                pitches[placed] = pitch;
            }
            if (placed == faces.length) {
                for (int i = 0; i < firstContact; i++) clicks.consume();
                clicks.shift(shift);
                if (partialOpening && pitches[placed] > 88) {
                    // The final side can be almost directly below a lower slab launch.
                    // Ease out before the contact so the continuing return stays below 90 degrees.
                    times = java.util.Arrays.copyOf(times, times.length + 1);
                    pitches = java.util.Arrays.copyOf(pitches, pitches.length + 1);
                    times[placed + 1] = times[placed];
                    times[placed] -= 2;
                    pitches[placed + 1] = pitches[placed];
                }
                return new FlatLine(arc, times, pitches, true);
            }
        }
        return null;
    }

    // Fit all intermediate contacts on a single progressing stroke. A greedy sequence can
    // spend its first three clicks near vertical, then hold still while the last face arrives.
    private static FlatLine spacedOpening(FlatLine.Arc arc, float initial, Window[][] faces, int[] supportNeeded,
                                          int landingTick, long start, long firstMove, ClickCadence clicks, boolean fast, int lastTick) {
        int blocks = faces.length;
        int latestFirst = blocks == 5 ? landingTick - (fast ? 5 : 6) : landingTick - 1;
        lastTick = Math.min(HORIZON, lastTick);
        boolean grouped = blocks == 4 && fast && SprintBridge.queueNextTickSelected();
        if (grouped) {
            // Start this queued variant one tick earlier. Keep the steepest final
            // faces on separate delivery boundaries so the camera can travel between them.
            latestFirst = Math.min(latestFirst, lastTick - 2);
        }
        FlatLine chosenLine = null;
        int chosenFirst = -1, chosenTick = -1;
        double chosenError = Double.POSITIVE_INFINITY;
        for (int firstSlot = 23; firstSlot >= 0; firstSlot--) {
            long first = clicks.contact(firstSlot);
            int firstTick = contactTick(first, firstMove);
            if (chosenLine != null && firstTick < chosenTick) break;
            if (firstTick < 1 || firstTick > Math.max(1, latestFirst) || supportNeeded[firstTick] > 0) continue;
            Window firstFace = faces[0][firstTick];
            if (firstFace == null) continue;
            float firstPitch = Math.max((firstFace.low + firstFace.high)/2, initial + .05f);
            if (firstFace.margin(firstPitch) < .12) continue;
            FlatLine best = null;
            double bestError = Double.POSITIVE_INFINITY;
            for (int lastSlot = firstSlot + blocks - 1; lastSlot < 24; lastSlot++) {
                long last = clicks.contact(lastSlot);
                int tick = contactTick(last, firstMove);
                if (tick > lastTick) break;
                Window lastFace = faces[blocks - 1][tick];
                if (lastFace == null || supportNeeded[tick] >= blocks) continue;
                // Near the lip the last face can be a fraction of a degree wide.
                // Its midpoint leaves room on both sides of the real contact.
                float lastPitch = (lastFace.low + lastFace.high) * .5f;
                if (lastPitch <= firstPitch) continue;
                long[] times = new long[blocks + 1];
                float[] pitches = new float[blocks + 1];
                times[0] = blocks == 4 ? openingStrokeStart(start, first) : Math.max(start, first - STEP * 3/2);
                times[1] = first;
                times[blocks] = last;
                pitches[0] = initial;
                pitches[1] = firstPitch;
                pitches[blocks] = lastPitch;
                int prevSlot = firstSlot;
                double error = .1 * (lastTick - tick);
                for (int index = 1; index < blocks - 1; index++) {
                    double closest = Double.POSITIVE_INFINITY;
                    int chosen = -1;
                    for (int slot = prevSlot + 1; slot <= lastSlot - (blocks - 1 - index); slot++) {
                        long at = clicks.contact(slot);
                        int t = contactTick(at, firstMove);
                        Window face = faces[index][t];
                        if (face == null || supportNeeded[t] > index) continue;
                        double u = (at-first)/(double)(last-first);
                        float target = (float)(firstPitch + (lastPitch-firstPitch)*u);
                        float margin = (face.high - face.low)*.18f;
                        float p = Math.max(pitches[index]+.05f, Math.max(face.low + margin, Math.min(face.high-margin, target)));
                        if (p > face.high-margin || p >= lastPitch) continue;
                        double deviation = Math.abs(p - target) + 3*Math.abs(u - index/(double)(blocks-1));
                        if (grouped && t == tick) deviation += 3 * (lastPitch - p);
                        if (deviation >= closest) continue;
                        closest = deviation;
                        chosen = slot;
                        times[index+1] = at;
                        pitches[index+1] = p;
                    }
                    if (chosen < 0) { error = Double.POSITIVE_INFINITY; break; }
                    prevSlot = chosen;
                    error += closest;
                }
                if (grouped && Double.isFinite(error)) {
                    error += 6 * groupPitchTravel(times, pitches, faces, firstMove);
                }
                if (error < bestError) {
                    best = new FlatLine(arc, times, pitches, blocks == 4);
                    bestError = error;
                }
            }
            if (best != null) {
                if (bestError < chosenError) {
                    chosenError = bestError;
                    chosenFirst = firstSlot;
                    chosenTick = firstTick;
                    chosenLine = best;
                }
                if (!grouped) break;
            }
        }
        for (int i = 0; i < chosenFirst; i++) clicks.consume();
        return chosenLine;
    }

    private static long openingStrokeStart(long available, long firstContact) {
        return Math.max(available, firstContact - STEP * 9 / 4);
    }

    private static double groupPitchTravel(long[] times, float[] pitches, Window[][] faces, long firstMove) {
        double travel = 0;
        for (int first = 1; first < times.length; ) {
            int tick = contactTick(times[first], firstMove), end = first + 1;
            while (end < times.length && contactTick(times[end], firstMove) == tick) end++;
            if (end - first > 1) {
                float low = pitches[first - 1], high = 90;
                for (int i = first; i < end; i++) {
                    Window w = faces[i - 1][tick];
                    float margin = (w.high - w.low) * .12f;
                    low = Math.max(low, w.low + margin);
                    high = Math.min(high, w.high - margin);
                }
                float middle = (low + high) / 2;
                for (int i = first; i < end; i++) {
                    Window w = faces[i - 1][tick];
                    float margin = (w.high - w.low) * .12f;
                    pitches[i] = Math.max(pitches[i - 1], Math.clamp(middle, w.low + margin, w.high - margin));
                    if (pitches[i] > w.high - margin) return Double.POSITIVE_INFINITY;
                }
                travel += pitches[end - 1] - pitches[first];
            }
            if (end < times.length && pitches[end - 1] > pitches[end]) return Double.POSITIVE_INFINITY;
            first = end;
        }
        return travel;
    }

    private static int contactTick(long sample, long firstMove) {
        return (int)Math.ceil((sample - firstMove)/(double)STEP);
    }

    private static Window window(ClientPlayerEntity player, Vec3d eye, BridgeAim.Face face, FlatLine.Arc arc,
                                 boolean realAnchor, boolean partialFace, double minimumDistance) {
        Vec3d normal = face.side().getDoubleVector();
        Vec3d center = Vec3d.ofCenter(face.anchor()).add(normal.multiply(0.5));
        double distance = eye.subtract(center).dotProduct(normal);
        if (distance <= minimumDistance) return null;
        float low = 90, high = -90;
        Window bestPatch = null;
        int previousHeight = -1;
        double previousPlane = Double.NaN;
        // Use actual face heights instead of an angular grid: the last face can subtend less than one degree.
        for (int n=1; n<20; n++) {
            double drop = eye.y-face.anchor().getY()-n/20.0;
            float pitch = (float)Math.toDegrees(Math.atan2(drop, distance));
            Vec3d direction = player.getRotationVector(0, arc.yaw(pitch));
            double run = distance / -direction.dotProduct(normal);
            pitch = (float)Math.toDegrees(Math.atan2(drop,run));
            Vec3d point = eye.add(direction.multiply(run));
            if (run<=0 || run*run+drop*drop > player.getBlockInteractionRange()*player.getBlockInteractionRange()) continue;
            double width = face.side().getOffsetX()!=0 ? point.z-face.anchor().getZ() : point.x-face.anchor().getX();
            if (width<0.025 || width>0.975) continue;
            if (realAnchor) {
                Vec3d ray=player.getRotationVector(pitch,arc.yaw(pitch)).multiply(player.getBlockInteractionRange());
                var hit=player.getEntityWorld().raycast(new RaycastContext(eye,eye.add(ray),
                        RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,player));
                if (hit.getType()!=HitResult.Type.BLOCK || !face.matches(hit)) continue;
                if (partialFace) {
                    // A stair's upper and lower risers can both face us with a tread
                    // between them. A midpoint spanning both can hit the tread.
                    double plane = hit.getPos().dotProduct(normal);
                    if (n != previousHeight + 1 || Math.abs(plane - previousPlane) > 1e-5) {
                        low = 90;
                        high = -90;
                    }
                    previousHeight = n;
                    previousPlane = plane;
                }
            }
            low = Math.min(low,pitch);
            high = Math.max(high,pitch);
            if (partialFace && (bestPatch == null || high - low > bestPatch.high - bestPatch.low))
                bestPatch = new Window(low, high);
        }
        if (partialFace) return bestPatch;
        return low<=high ? new Window(low,high) : null;
    }

    private static double score(FlatLine line, Window[][] faces, long firstMove, int first, ClickCadence clicks, long offset, int[] supportNeeded) {
        int index=first, previousTick=0;
        long previousClientTick=Long.MIN_VALUE;
        double worst=1, sum=0, carry=0;
        for(int i=0; i<16 && index<faces.length; i++) {
            long t=clicks.contact(i) + offset;
            int tick=(int)Math.ceil((t-firstMove)/(double)STEP);
            if(tick<=previousTick) continue;
            if(tick>HORIZON) break;
            if (supportNeeded != null && supportNeeded[tick] > index) break;
            if (supportNeeded != null && t / STEP == previousClientTick) continue;
            Window face=faces[index][tick];
            if(face==null) continue;
            double margin=face.margin(line.pitch(t));
            if(margin < (supportNeeded == null ? 0 : 0.10)) continue;
            if (first == 0 && index == faces.length - 1) {
                // Among feasible openers, prefer a fourth click while the arc is still moving.
                carry = Math.min(0.18, Math.abs(line.pitch(t)-line.pitch(t-32)) * 0.25);
            }
            if (first > 0 && index == faces.length - 1) {
                // Prefer a broad fourth-face window. If the first contact arrives late,
                // the next ordinary click can still hit along the very same stroke.
                long next = clicks.contact(i + 1);
                int nextTick = (int)Math.ceil((next - firstMove) / (double)STEP);
                Window nextFace = nextTick <= HORIZON ? faces[index][nextTick] : null;
                if (nextFace != null) carry = Math.max(0, Math.min(0.4, nextFace.margin(line.pitch(next))));
            }
            worst=Math.min(worst, margin);
            sum+=margin;
            index++;
            previousTick=tick;
            previousClientTick=t / STEP;
        }
        if (supportNeeded != null && index != faces.length) return Double.NEGATIVE_INFINITY;
        return 10*index + worst + sum*0.15 - previousTick*0.12 + carry;
    }
}
