package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.Difficulty.EASY
import com.priyanshu.trivio.data.model.Difficulty.HARD
import com.priyanshu.trivio.data.model.Difficulty.MEDIUM
import com.priyanshu.trivio.data.model.Round
import javax.inject.Inject
import javax.inject.Singleton

/** Rounds per category: each pairs an interviewer who fits the topic with a question level. */
@Singleton
class FakeInterviewRepository @Inject constructor() : InterviewRepository {

    override fun rounds(category: Category): List<Round> = when (category) {
        Category.PROJECTS -> listOf(
            Round("intern", EASY, "Project walkthrough", "Explain what you built",
                "Walks through your projects step by step and checks you can explain every part.",
                listOf("Clarity", "Basics")),
            Round("manager", MEDIUM, "Impact and ownership", "Hiring Manager",
                "Asks what you owned, how you measured results and what you would do differently.",
                listOf("Impact", "Decisions")),
            Round("senior", HARD, "Technical deep dive", "Senior Engineer",
                "Picks one design choice at a time and asks why, until the trade-off is clear.",
                listOf("Depth", "Trade-offs")),
        )
        Category.DSA -> listOf(
            Round("intern", EASY, "Warm-up", "Internship Interviewer",
                "Classic problems at a steady pace. Gives small hints when you are stuck.",
                listOf("Fundamentals", "Hints")),
            Round("senior", MEDIUM, "Coding round", "Senior Engineer",
                "Typical interview problems. Expects an approach, its complexity and edge cases.",
                listOf("Approach", "Complexity")),
            Round("senior", HARD, "Hard round", "Senior Engineer",
                "Harder problems and optimisation follow-ups, like a top-company onsite.",
                listOf("Optimise", "Edge cases")),
        )
        Category.SYSTEM_DESIGN -> listOf(
            Round("intern", EASY, "Design basics", "Internship Interviewer",
                "Components, data flow and storage for small systems, one step at a time.",
                listOf("Components", "Data flow")),
            Round("senior", MEDIUM, "Design round", "Senior Engineer",
                "Design a real system end to end and defend your choices.",
                listOf("Trade-offs", "Storage")),
            Round("senior", HARD, "Scale and failure", "Senior Engineer",
                "Takes your design to millions of users and asks what breaks first.",
                listOf("Scaling", "Failures")),
        )
        Category.ARCHITECTURE -> listOf(
            Round("intern", EASY, "Code structure", "Internship Interviewer",
                "How your code is organised into modules, layers and APIs.",
                listOf("Modules", "APIs")),
            Round("senior", MEDIUM, "Architecture review", "Senior Engineer",
                "Patterns, boundaries and testing in your own projects.",
                listOf("Patterns", "Testing")),
            Round("senior", HARD, "Hard trade-offs", "Senior Engineer",
                "Concurrency, reliability and the decisions you would revisit.",
                listOf("Concurrency", "Reliability")),
        )
        Category.BEHAVIORAL -> listOf(
            Round("hr", EASY, "Getting to know you", "HR Interviewer",
                "Your story, motivation and why this role. Friendly and relaxed.",
                listOf("Story", "Motivation")),
            Round("manager", MEDIUM, "Ownership and teamwork", "Hiring Manager",
                "Concrete examples of ownership and collaboration, using the STAR method.",
                listOf("STAR", "Teamwork")),
            Round("manager", HARD, "Tough questions", "Hiring Manager",
                "Conflict, failure and pressure. Follows up until the example is specific.",
                listOf("Conflict", "Failure")),
        )
        Category.WHAT_IF -> listOf(
            Round("sre", EASY, "Single failure", "On-call Lead",
                "One component of your project fails. What do users see, and what do you do first?",
                listOf("Impact", "First fix")),
            Round("sre", MEDIUM, "Incident drill", "On-call Lead",
                "A failure under real load. Walk through impact, detection, mitigation and prevention.",
                listOf("Detection", "Mitigation")),
            Round("sre", HARD, "Cascading failure", "On-call Lead",
                "One failure triggers the next. Every fix you suggest has a side effect to handle.",
                listOf("Blast radius", "Trade-offs")),
        )
    }
}
