package dev.retroclassic.insertshim;

import android.content.Context;

/**
 * PLACEHOLDER. When the new owner signs in to the private network, the console is meant to tell
 * the home server so an invite can be sent out to them.
 *
 * Nothing is sent yet: the server side doesn't exist. This records that the step was reached, so
 * the welcome run reads correctly end to end, and leaves one obvious place to wire it up.
 *
 * To finish it: put the endpoint in {@link ShimConfig#inviteHook}, then POST to it from here on a
 * background thread (device name and the time are all it should need). Keep it best-effort, and
 * never block the welcome page on the network.
 */
final class Invite {

    private Invite() { }

    static void request(Context c) {
        maybeSend(c);
    }

    /**
     * Called once the console is actually on the tailnet. That's the moment the server becomes
     * reachable at its own tailnet address, so no port has to be open to the internet: the console
     * dials out, from inside the network, to a machine only the network can see.
     */
    static void maybeSend(Context c) {
        if (ShimConfig.inviteSent(c)) return;
        String hook = ShimConfig.inviteHook(c);
        if (hook == null || hook.trim().isEmpty()) {
            Diag.log("invite: on the tailnet, but no endpoint set (placeholder)");
            return;
        }
        if (!Tailscale.isUp()) {
            Diag.log("invite: not on the tailnet yet, holding off");
            return;
        }
        Diag.log("invite: ready to send to " + hook + " — sending isn't built yet (placeholder)");
    }
}
