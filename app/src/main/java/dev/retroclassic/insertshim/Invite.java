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
        String hook = ShimConfig.inviteHook(c);
        if (hook == null || hook.trim().isEmpty()) {
            Diag.log("invite: no endpoint set, nothing sent (placeholder)");
            return;
        }
        Diag.log("invite: endpoint set but sending isn't built yet: " + hook);
    }
}
