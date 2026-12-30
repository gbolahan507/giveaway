package io.github.gbolahan507.giveaway

import groovy.json.JsonSlurper
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.test.web.servlet.MockMvc
import spock.lang.Specification

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post

/**
 * Authentication, end to end through the real filter chain.
 *
 * Deliberately NOT @Transactional: these go through MockMvc, and the
 * registrations have to be visible to the next request. Every run uses
 * fresh emails so it can run repeatedly against the dev database.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthSpec extends Specification {

    static final String PASSWORD = "password123"

    @Autowired MockMvc mvc
    @Autowired JwtDecoder jwtDecoder

    String suffix = UUID.randomUUID().toString().take(8)

    // --- helpers ---------------------------------------------------------

    private MockHttpServletResponse postJson(String path, String json,
                                             String token = null,
                                             Map<String, String> extra = [:]) {
        def req = post(path).contentType(MediaType.APPLICATION_JSON).content(json)
        if (token) req.header("Authorization", "Bearer ${token}")
        extra.each { k, v -> req.header(k, v) }
        mvc.perform(req).andReturn().response
    }

    private MockHttpServletResponse read(String path,
                                         String token = null,
                                         Map<String, String> extra = [:]) {
        def req = get(path)
        if (token) req.header("Authorization", "Bearer ${token}")
        extra.each { k, v -> req.header(k, v) }
        mvc.perform(req).andReturn().response
    }

    private Map body(MockHttpServletResponse response) {
        new JsonSlurper().parseText(response.contentAsString) as Map
    }

    /** Registers an account and logs it in. Returns the login response. */
    private Map account(String name) {
        def email = "${name.toLowerCase()}-${suffix}@test.local"
        postJson("/auth/register",
                """{"displayName":"${name}","email":"${email}","password":"${PASSWORD}"}""")
        body(postJson("/auth/login", """{"email":"${email}","password":"${PASSWORD}"}"""))
    }

    private static String itemJson(String title) {
        """{"title":"${title}","description":"written by a spec",
            "category":"BOOKS","area":"Luton","contact":"07700 900000"}"""
    }

    // --- register --------------------------------------------------------

    def "register returns the new user and never the password hash"() {
        when:
        def response = postJson("/auth/register",
                """{"displayName":"New Person","email":"new-${suffix}@test.local","password":"${PASSWORD}"}""")

        then:
        response.status == 201

        and: "the entity is never serialised"
        !response.contentAsString.contains("passwordHash")
        !response.contentAsString.contains("password")

        and:
        body(response).displayName == "New Person"
        body(response).id != null
    }

    def "a second registration with the same email is a conflict"() {
        given:
        def email = "dupe-${suffix}@test.local"
        def payload = """{"displayName":"First","email":"${email}","password":"${PASSWORD}"}"""

        expect:
        postJson("/auth/register", payload).status == 201
        postJson("/auth/register", payload).status == 409
    }

    def "a password shorter than the minimum is rejected before any hashing"() {
        when:
        def response = postJson("/auth/register",
                """{"displayName":"Short","email":"short-${suffix}@test.local","password":"abc"}""")

        then:
        response.status == 400
        response.contentAsString.contains("password")
    }

    // --- login -----------------------------------------------------------

    def "login returns a token whose subject is the user's id"() {
        given:
        def login = account("Subject")

        when:
        def jwt = jwtDecoder.decode(login.token as String)

        then: "the claim the API will trust is the id, not the email"
        jwt.subject == login.user.id

        and: "iss is a plain name, not a URL — jwt.getIssuer() would assume one"
        jwt.getClaimAsString("iss") == "giveaway-api"

        and: "valid for a day, and the client is told so"
        login.expiredInseconds == 86400
        jwt.expiresAt.epochSecond - jwt.issuedAt.epochSecond == 86400
    }

    def "a wrong password and an unknown email are indistinguishable"() {
        given:
        def email = "real-${suffix}@test.local"
        postJson("/auth/register",
                """{"displayName":"Real","email":"${email}","password":"${PASSWORD}"}""")

        when: "the account exists but the password is wrong"
        def wrongPassword = postJson("/auth/login",
                """{"email":"${email}","password":"not-the-password"}""")

        and: "the account does not exist at all"
        def noSuchUser = postJson("/auth/login",
                """{"email":"ghost-${suffix}@test.local","password":"${PASSWORD}"}""")

        then: "same status and byte-for-byte the same body — nothing to probe with"
        wrongPassword.status == 401
        noSuchUser.status == 401
        wrongPassword.contentAsString == noSuchUser.contentAsString
    }

    // --- the token actually guards things --------------------------------

    def "a write without a token is refused"() {
        expect:
        postJson("/items", itemJson("No token")).status == 401
    }

    def "a write with a token is attributed to the token's subject"() {
        given:
        def poster = account("Poster")

        when:
        def response = postJson("/items", itemJson("With token"), poster.token as String)

        then:
        response.status == 201

        and: "nothing in the request said who posted it"
        body(response).postedByName == "Poster"
    }

    /**
     * The regression this whole change exists for. Before JWT, identity came
     * from a header, so any account could act as any other by typing their id.
     */
    def "the old identity header cannot override the token"() {
        given:
        def victim = account("Victim")
        def attacker = account("Attacker")

        when: "the attacker sends their own valid token and the victim's id"
        def response = postJson("/items", itemJson("Forged"),
                attacker.token as String,
                ["Giveaway-User-Id": victim.user.id as String])

        then:
        response.status == 201

        and: "the header is ignored — the signed claim wins"
        body(response).postedByName == "Attacker"
        body(response).postedByName != "Victim"
    }

    // --- what the public may see -----------------------------------------

    def "browsing stays open, and an anonymous reader never sees contact"() {
        given:
        def poster = account("Public")
        def item = body(postJson("/items", itemJson("Publicly visible"), poster.token as String))

        expect: "the list is readable with no token at all"
        read("/items").status == 200

        and: "so is a single item"
        def anonymous = read("/items/${item.id}")
        anonymous.status == 200

        and: "but the contact details are not in it"
        body(anonymous).contact == null
        body(anonymous).title == "Publicly visible"

        and: "while the poster, identified by their token, does see them"
        body(read("/items/${item.id}", poster.token as String)).contact == "07700 900000"
    }
}
