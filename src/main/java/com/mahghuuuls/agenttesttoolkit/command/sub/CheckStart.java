package com.mahghuuuls.agenttesttoolkit.command.sub;

import com.mahghuuuls.agenttesttoolkit.bundle.BundleCheck;
import com.mahghuuuls.agenttesttoolkit.bundle.BundleDefinition;
import com.mahghuuuls.agenttesttoolkit.bundle.Bundles;
import com.mahghuuuls.agenttesttoolkit.net.ClientCapabilities;
import com.mahghuuuls.agenttesttoolkit.scenario.ScenarioCheckpoint;
import com.mahghuuuls.agenttesttoolkit.scenario.Scenarios;
import com.mahghuuuls.agenttesttoolkit.state.ToolkitState;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;

import java.util.HashSet;
import java.util.Set;

/** What a run of a bundle would find if it started now: the session, its fixtures and the clients. */
final class CheckStart implements BundleCheck.Start {

    private final MinecraftServer server;
    private final boolean session;
    private final boolean operator;
    private final Set<String> fixtures;

    private CheckStart(MinecraftServer server, boolean session, boolean operator, Set<String> fixtures) {
        this.server = server;
        this.session = session;
        this.operator = operator;
        this.fixtures = fixtures;
    }

    static CheckStart now(MinecraftServer server, BundleDefinition bundle) {
        boolean session = ToolkitState.hasActiveSession();
        boolean operator = ToolkitState.getOperator() != null;
        Set<String> fixtures = new HashSet<String>();
        ScenarioCheckpoint resumes = Bundles.scheduler().getCurrentExecution() == null ? Scenarios.current(server) : null;
        if (resumes != null && resumes.refusalFor(bundle.getName(), bundle.getHash()) == null) {
            // The bundle a scenario goes on with: its run puts these back before its first command.
            session |= resumes.getSession() != null;
            operator |= resumes.getOperatorUuid() != null;
            for (ScenarioCheckpoint.Fixture fixture : resumes.getFixtures()) {
                fixtures.add(fixture.handle);
            }
        }
        return new CheckStart(server, session, operator, fixtures);
    }

    @Override
    public boolean hasSession() {
        return session;
    }

    @Override
    public boolean hasOperator() {
        return operator;
    }

    @Override
    public boolean hasFixture(String handle) {
        return fixtures.contains(handle) || ToolkitState.getFixtureUuid(handle) != null
                || ToolkitState.getClearedFixtureUuid(handle) != null;
    }

    @Override
    public String clientVersion(String player) {
        EntityPlayerMP online = server.getPlayerList().getPlayerByUsername(player);
        return online == null ? null : ClientCapabilities.helloVersion(online);
    }
}
