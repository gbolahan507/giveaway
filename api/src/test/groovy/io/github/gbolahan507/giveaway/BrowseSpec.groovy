package io.github.gbolahan507.giveaway.item

import io.github.gbolahan507.giveaway.auth.User
import io.github.gbolahan507.giveaway.auth.UserRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.domain.PageRequest
import spock.lang.Specification

/**
 * Note: deliberately NOT @Transactional, for the same reason as
 * ClaimConcurrencySpec — and because the dev database already holds
 * items from manual testing. Every item here is posted into an area
 * name unique to this run, so the assertions can't be polluted by
 * rows this spec didn't create.
 */
@SpringBootTest
class BrowseSpec extends Specification {

    @Autowired ItemService itemService
    @Autowired ItemRepository itemRepository
    @Autowired UserRepository userRepository

    String here          // the area under test
    String elsewhere     // a second area, to prove filtering excludes
    UUID posterId
    UUID claimerId
    List<UUID> itemIds = []

    def setup() {
        def suffix = UUID.randomUUID().toString().take(8)
        here      = "Here-${suffix}"
        elsewhere = "Elsewhere-${suffix}"

        posterId  = userRepository.save(
                new User("poster-${suffix}@test.local", "x", "Poster")).id
        claimerId = userRepository.save(
                new User("claimer-${suffix}@test.local", "x", "Claimer")).id

        // oldest first, so the newest-first assertion has something to prove.
        // the sleeps keep postedAt strictly increasing.
        itemIds << post("Oldest", Category.FURNITURE, here)
        sleep 5
        itemIds << post("Middle", Category.FURNITURE, here)
        sleep 5
        itemIds << post("Newest", Category.BOOKS, here)
        sleep 5
        itemIds << post("Somewhere else", Category.FURNITURE, elsewhere)
    }

    private UUID post(String title, Category category, String area) {
        itemService.post(
                new CreateItemRequest(title, "Collection only",
                        category, area, "07700 900000"),
                posterId).id()
    }

    def cleanup() {
        itemIds.each { itemRepository.deleteById(it) }
        userRepository.deleteById(claimerId)
        userRepository.deleteById(posterId)
    }

    def "filtering by area returns only that area, and the count agrees"() {
        when: "we browse one area"
        def page = itemService.browse(here, null, null, PageRequest.of(0, 20))

        then: "only its items come back"
        page.content.size() == 3
        page.content.every { it.area() == here }

        and: "the count query saw the same filter as the row query"
        page.totalElements == 3
    }

    def "no filters at all returns everything, including the other area"() {
        when:
        def page = itemService.browse(null, null, null, PageRequest.of(0, 50))

        then: "all four of this run's items are present"
        itemIds.every { id -> page.content.any { it.id() == id } }
    }

    def "newest is first"() {
        when:
        def page = itemService.browse(here, null, null, PageRequest.of(0, 20))

        then:
        page.content*.title() == ["Newest", "Middle", "Oldest"]
    }

    def "filters combine"() {
        when: "area and category together"
        def page = itemService.browse(here, Category.BOOKS, null, PageRequest.of(0, 20))

        then:
        page.content.size() == 1
        page.content[0].title() == "Newest"
        page.totalElements == 1
    }

    def "status filter follows a claim"() {
        given: "one of the three is claimed"
        itemService.claim(itemIds[0], claimerId)

        when:
        def available = itemService.browse(here, null, ItemStatus.AVAILABLE, PageRequest.of(0, 20))
        def claimed   = itemService.browse(here, null, ItemStatus.CLAIMED,   PageRequest.of(0, 20))

        then:
        available.totalElements == 2
        claimed.totalElements == 1
        claimed.content[0].title() == "Oldest"
    }

    def "paging splits the area into two pages"() {
        when:
        def first  = itemService.browse(here, null, null, PageRequest.of(0, 2))
        def second = itemService.browse(here, null, null, PageRequest.of(1, 2))

        then: "two rows, then one — but the total is the same on both"
        first.content.size() == 2
        second.content.size() == 1
        first.totalElements == 3
        second.totalElements == 3
        first.totalPages == 2
    }

    def "a summary never carries the contact or the description"() {
        when:
        def summary = itemService.browse(here, null, null, PageRequest.of(0, 20)).content[0]

        then: "the record has no such components at all"
        !ItemSummary.recordComponents*.name.contains("contact")
        !ItemSummary.recordComponents*.name.contains("description")

        and: "and the one we did ask for is populated"
        summary.postedByName() == "Poster"
    }
}
