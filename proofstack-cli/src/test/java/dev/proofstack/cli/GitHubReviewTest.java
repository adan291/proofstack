package dev.proofstack.cli;

import dev.proofstack.adapter.in.github.GitHubProjectSource.Repository;
import dev.proofstack.core.domain.*;
import org.junit.jupiter.api.Test;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class GitHubReviewTest {
    private static Project repo(String name, String summary) {
        return new Project("stable", name, summary, null, null, List.of("Java"), List.of(),
                List.of(new Link("GitHub", "https://github.com/ada/" + name)), List.of(), List.of());
    }

    @Test void tracksRenamesKeepsHumanTextAndIsIdempotent() {
        var local = new Profile(new PersonalInfo("Ada", "Dev", null, null, null, List.of()), List.of(), List.of(),
                List.of(repo("old", "My text")), List.of(), List.of(), List.of());
        var log = new StringWriter();
        var out = new PrintWriter(log);
        var first = GitHubReview.review(local, List.of(new Repository("42", repo("old", "Old"))), List.of(), out);
        assertThat(first.profile()).isEqualTo(local);
        var upstream = List.of(new Repository("42", repo("new", "New")));
        var associated = GitHubReview.associate(local, upstream, List.of(), java.util.Map.of("stable", "42"));
        var migrated = GitHubReview.review(local, upstream, associated, out).profile().projects().getFirst();
        assertThat(migrated.links().getFirst().url()).endsWith("/new");
        assertThat(migrated.name()).isEqualTo("old");
        assertThat(migrated.summary()).isEqualTo("My text");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                GitHubReview.associate(local, upstream, first.rows(), java.util.Map.of("stable", "42")))
                .isInstanceOf(IllegalArgumentException.class);
        var next = GitHubReview.review(local, upstream, first.rows(), out);
        assertThat(next.profile().projects()).containsExactly(repo("new", "My text"));
        assertThat(log.toString()).contains("conflict, kept local");
        assertThat(GitHubReview.review(next.profile(), upstream, next.rows(), out)).isEqualTo(next);
        assertThat(GitHubReview.review(next.profile(), List.of(), next.rows(), out)).isEqualTo(next);
    }
}
