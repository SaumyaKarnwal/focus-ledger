package io.focusledger.grpc

import focusledger.v1.LedgerServiceGrpc.LedgerServiceBlockingStub
import focusledger.v1.LedgerServiceOuterClass.CreateEpisodeRequest
import focusledger.v1.LedgerServiceOuterClass.DeleteEpisodeRequest
import focusledger.v1.LedgerServiceOuterClass.GetAccountRequest
import focusledger.v1.LedgerServiceOuterClass.ListEpisodesRequest
import focusledger.v1.LedgerServiceOuterClass.UpdateEpisodeRequest
import focusledger.v1.Model
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.grpc.RpcTest.Companion.mask
import io.grpc.Status
import io.grpc.StatusRuntimeException
import java.util.UUID
import java.util.stream.Stream
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

/** The episode RPCs (docs/personal-features.md, "Episodes"). */
class EpisodeRpcTest {
    private val server = GrpcTestServer()

    @AfterEach
    fun stop() {
        server.stop()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("episodeCalls")
    fun episodeRpc_withoutTheFlag_isPermissionDenied(
        name: String,
        call: (LedgerServiceBlockingStub) -> Any,
    ) {
        val browser = server.signedIn()

        val error = assertThrows<StatusRuntimeException> { call(browser.stub) }

        assertEquals(Status.Code.PERMISSION_DENIED, error.status.code)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("episodeCalls")
    fun episodeRpc_withNoSession_isUnauthenticated(
        name: String,
        call: (LedgerServiceBlockingStub) -> Any,
    ) {
        val error = assertThrows<StatusRuntimeException> { call(server.browser().stub) }

        assertEquals(Status.Code.UNAUTHENTICATED, error.status.code)
    }

    @Test
    fun createUpdateList_roundTrip() {
        val browser = withEpisodes()

        val created =
            browser.stub
                .createEpisode(create(Model.Emotion.EMOTION_ANXIOUS).setNote("the meeting").build())
                .episode
        val ended =
            browser.stub
                .updateEpisode(
                    UpdateEpisodeRequest.newBuilder()
                        .setEpisodeId(created.id)
                        .setEndedAt(server.clock.now.toProto())
                        .setIntensity(3)
                        .setTrigger(Model.EpisodeTrigger.EPISODE_TRIGGER_WORK_PRESSURE)
                        .setUpdateMask(mask("ended_at", "intensity", "trigger"))
                        .build()
                )
                .episode
        val listed =
            browser.stub.listEpisodes(ListEpisodesRequest.getDefaultInstance()).episodesList

        assertFalse(created.hasEndedAt())
        assertEquals("the meeting", ended.note)
        assertEquals(3, ended.intensity)
        assertEquals(Model.EpisodeTrigger.EPISODE_TRIGGER_WORK_PRESSURE, ended.trigger)
        assertEquals(listOf(ended), listed)
    }

    @Test
    fun create_unspecifiedEmotion_isInvalid() {
        val browser = withEpisodes()

        val error =
            assertThrows<StatusRuntimeException> {
                browser.stub.createEpisode(create(Model.Emotion.EMOTION_UNSPECIFIED).build())
            }

        assertEquals(Status.Code.INVALID_ARGUMENT, error.status.code)
    }

    @Test
    fun update_withoutMask_isInvalid() {
        val browser = withEpisodes()
        val created = browser.stub.createEpisode(create(Model.Emotion.EMOTION_SAD).build()).episode

        val error =
            assertThrows<StatusRuntimeException> {
                browser.stub.updateEpisode(
                    UpdateEpisodeRequest.newBuilder().setEpisodeId(created.id).setNote("x").build()
                )
            }

        assertEquals(Status.Code.INVALID_ARGUMENT, error.status.code)
    }

    @Test
    fun userIsolation_episodeOfA_isNotFoundForBAndUnchanged() {
        val userA = withEpisodes()
        val userB = withEpisodes()
        val episodeA = userA.stub.createEpisode(create(Model.Emotion.EMOTION_HURT).build()).episode

        val error =
            assertThrows<StatusRuntimeException> {
                userB.stub.updateEpisode(
                    UpdateEpisodeRequest.newBuilder()
                        .setEpisodeId(episodeA.id)
                        .setNote("taken")
                        .setUpdateMask(mask("note"))
                        .build()
                )
            }

        assertEquals(Status.Code.NOT_FOUND, error.status.code)
        val deleteError =
            assertThrows<StatusRuntimeException> {
                userB.stub.deleteEpisode(
                    DeleteEpisodeRequest.newBuilder().setEpisodeId(episodeA.id).build()
                )
            }
        assertEquals(Status.Code.NOT_FOUND, deleteError.status.code)
        assertEquals(
            emptyList<Model.EpisodePb>(),
            userB.stub.listEpisodes(ListEpisodesRequest.getDefaultInstance()).episodesList,
        )
        assertEquals(
            listOf(episodeA),
            userA.stub.listEpisodes(ListEpisodesRequest.getDefaultInstance()).episodesList,
        )
    }

    private fun withEpisodes(): Browser =
        server.signedIn().also { browser ->
            val id = browser.stub.getAccount(GetAccountRequest.getDefaultInstance()).account.id
            server.services.enable(UserId(UUID.fromString(id)), Feature.EPISODES)
        }

    companion object {
        fun create(emotion: Model.Emotion): CreateEpisodeRequest.Builder =
            CreateEpisodeRequest.newBuilder()
                .setRequestId(UUID.randomUUID().toString())
                .setEmotion(emotion)

        @JvmStatic
        fun episodeCalls(): Stream<Arguments> =
            Stream.of(
                Arguments.of(
                    "CreateEpisode",
                    { stub: LedgerServiceBlockingStub ->
                        stub.createEpisode(create(Model.Emotion.EMOTION_SAD).build())
                    },
                ),
                Arguments.of(
                    "UpdateEpisode",
                    { stub: LedgerServiceBlockingStub ->
                        stub.updateEpisode(
                            UpdateEpisodeRequest.newBuilder()
                                .setEpisodeId(UUID.randomUUID().toString())
                                .setNote("x")
                                .setUpdateMask(mask("note"))
                                .build()
                        )
                    },
                ),
                Arguments.of(
                    "DeleteEpisode",
                    { stub: LedgerServiceBlockingStub ->
                        stub.deleteEpisode(
                            DeleteEpisodeRequest.newBuilder()
                                .setEpisodeId(UUID.randomUUID().toString())
                                .build()
                        )
                    },
                ),
                Arguments.of(
                    "ListEpisodes",
                    { stub: LedgerServiceBlockingStub ->
                        stub.listEpisodes(ListEpisodesRequest.getDefaultInstance())
                    },
                ),
            )
    }
}
