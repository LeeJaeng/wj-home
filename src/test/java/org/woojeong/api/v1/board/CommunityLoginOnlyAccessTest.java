package org.woojeong.api.v1.board;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.woojeong.api.v1.board.dto.CommunityBoardListDTO;
import org.woojeong.config.security.auth.jwt.JwtSettings;
import org.woojeong.config.security.auth.jwt.JwtTokenFactory;
import org.woojeong.config.security.auth.jwt.OptionalJwtAuthenticator;
import org.woojeong.config.security.user.WjUserInfo;
import org.woojeong.util.S3Uploader;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 방송실협조(type=file, category 4)는 로그인한 사용자만 목록·상세를 받는다.
 * DB·Spring 컨텍스트 없이 DAO를 가짜로 두고 컨트롤러~서비스 규칙만 확인한다.
 */
class CommunityLoginOnlyAccessTest {

    private static final String SIGNING_KEY = "test-signing-key";

    private BoardDao boardDao;
    private MockMvc publicMvc;
    private String validToken;
    private String wrongKeyToken;

    @BeforeEach
    void setUp() {
        boardDao = mock(BoardDao.class);
        when(boardDao.getCommunityBoardList(any())).thenReturn(Collections.emptyList());
        when(boardDao.getCommunityBoardFiles(any())).thenReturn(Collections.emptyList());
        when(boardDao.foundRows()).thenReturn(0L);

        BoardService boardService = new BoardService(mock(S3Uploader.class), boardDao);
        OptionalJwtAuthenticator authenticator = new OptionalJwtAuthenticator(settings(SIGNING_KEY));
        publicMvc = MockMvcBuilders
                .standaloneSetup(new BoardPublicRestController(boardService, authenticator))
                .build();

        validToken = new JwtTokenFactory(settings(SIGNING_KEY)).createAccessJwtToken(member()).getToken();
        wrongKeyToken = new JwtTokenFactory(settings("other-key")).createAccessJwtToken(member()).getToken();
    }

    // ---------- 공개 목록 ----------

    @Test
    void 공개목록_방송실협조_토큰없으면_401() throws Exception {
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "file").param("page", "1").param("init", "true"))
                .andExpect(status().isUnauthorized());
        verify(boardDao, never()).getCommunityBoardList(any());
    }

    @Test
    void 공개목록_방송실협조_틀린토큰이면_401() throws Exception {
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "file").param("page", "1").param("init", "true")
                        .header("Authorization", "Bearer " + wrongKeyToken))
                .andExpect(status().isUnauthorized());
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "file").param("page", "1").param("init", "true")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 공개목록_방송실협조_유효한토큰이면_200() throws Exception {
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "file").param("page", "1").param("init", "true")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isOk());
        assertThat(capturedQuery()).isEqualTo("AND category = 4 ");
    }

    @Test
    void 공개목록_다른분류는_토큰없어도_200() throws Exception {
        for (String type : new String[]{"notice", "paper", "photo", "edit", "mp3"}) {
            publicMvc.perform(get("/api/v1/public/board/community").param("type", type).param("page", "1").param("init", "false"))
                    .andExpect(status().isOk());
        }
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "paper").param("page", "1").param("init", "false")
                        .header("Authorization", "Bearer " + wrongKeyToken))
                .andExpect(status().isOk());
    }

    @Test
    void 공개목록_전체목록은_로그아웃이면_방송실협조를_뺀다() throws Exception {
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "all").param("page", "1").param("init", "false"))
                .andExpect(status().isOk());
        assertThat(capturedQuery()).contains("category <> 4");
    }

    @Test
    void 공개목록_전체목록은_로그인이면_그대로() throws Exception {
        publicMvc.perform(get("/api/v1/public/board/community").param("type", "all").param("page", "1").param("init", "false")
                        .header("Authorization", "Bearer " + validToken))
                .andExpect(status().isOk());
        assertThat(capturedQuery()).isNull();
    }

    // ---------- 공개 상세 ----------

    @Test
    void 공개상세_방송실협조글_토큰없거나틀리면_401() throws Exception {
        givenBoard(2379L, 4);
        publicMvc.perform(get("/api/v1/public/board/community/2379"))
                .andExpect(status().isUnauthorized());
        publicMvc.perform(get("/api/v1/public/board/community/2379").header("Authorization", "Bearer " + wrongKeyToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 공개상세_방송실협조글_유효한토큰이면_200() throws Exception {
        givenBoard(2379L, 4);
        publicMvc.perform(get("/api/v1/public/board/community/2379").header("Authorization", "Bearer " + validToken))
                .andExpect(status().isOk());
    }

    @Test
    void 공개상세_다른분류글은_토큰없어도_200() throws Exception {
        givenBoard(100L, 2);
        publicMvc.perform(get("/api/v1/public/board/community/100"))
                .andExpect(status().isOk());
    }

    // ---------- /api/v1/user (토큰 없으면 익명 사용자로 통과하는 경로) ----------

    @Test
    void 사용자경로_익명이면_방송실협조_목록과상세_401() throws Exception {
        givenBoard(2379L, 4);
        MockMvc anonymous = userMvc(new WjUserInfo());
        anonymous.perform(get("/api/v1/user/board/community").param("type", "file").param("page", "1").param("init", "true"))
                .andExpect(status().isUnauthorized());
        anonymous.perform(get("/api/v1/user/board/community/2379"))
                .andExpect(status().isUnauthorized());
        anonymous.perform(get("/api/v1/user/board/community").param("type", "all").param("page", "1").param("init", "false"))
                .andExpect(status().isOk());
        assertThat(capturedQuery()).contains("category <> 4");
    }

    @Test
    void 사용자경로_로그인이면_방송실협조_200() throws Exception {
        givenBoard(2379L, 4);
        MockMvc member = userMvc(member());
        member.perform(get("/api/v1/user/board/community").param("type", "file").param("page", "1").param("init", "true"))
                .andExpect(status().isOk());
        member.perform(get("/api/v1/user/board/community/2379"))
                .andExpect(status().isOk());
    }

    @Test
    void 분류판정은_숫자와문자열을_모두_처리한다() {
        assertThat(CommunityAccessPolicy.isLoginOnlyBoard(Collections.singletonMap("category", 4))).isTrue();
        assertThat(CommunityAccessPolicy.isLoginOnlyBoard(Collections.singletonMap("category", 4L))).isTrue();
        assertThat(CommunityAccessPolicy.isLoginOnlyBoard(Collections.singletonMap("category", "4"))).isTrue();
        assertThat(CommunityAccessPolicy.isLoginOnlyBoard(Collections.singletonMap("category", 3))).isFalse();
        assertThat(CommunityAccessPolicy.isLoginOnlyBoard(null)).isFalse();
    }

    // ---------- helpers ----------

    private String capturedQuery() {
        ArgumentCaptor<CommunityBoardListDTO> captor = ArgumentCaptor.forClass(CommunityBoardListDTO.class);
        verify(boardDao).getCommunityBoardList(captor.capture());
        return captor.getValue().getQuery();
    }

    private void givenBoard(Long idx, int category) {
        Map<String, Object> data = new HashMap<>();
        data.put("board_idx", idx);
        data.put("category", category);
        data.put("title", "t");
        when(boardDao.getCommunityBoard(anyMap())).thenReturn(data);
    }

    private MockMvc userMvc(WjUserInfo principal) {
        BoardService boardService = new BoardService(mock(S3Uploader.class), boardDao);
        return MockMvcBuilders.standaloneSetup(new BoardRestController(boardService))
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(MethodParameter parameter) {
                        return parameter.getParameterType().equals(WjUserInfo.class);
                    }

                    @Override
                    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                        return principal;
                    }
                })
                .build();
    }

    private static WjUserInfo member() {
        WjUserInfo user = new WjUserInfo();
        user.setUser_idx(1L);
        user.setUser_id("member");
        user.setUser_name("교인");
        user.setUser_phone("010");
        user.setAuthorities(Collections.singletonList(new SimpleGrantedAuthority("USER")));
        return user;
    }

    private static JwtSettings settings(String signingKey) {
        JwtSettings settings = new JwtSettings();
        ReflectionTestUtils.setField(settings, "TOKEN_EXPIRATION_TIME", 60);
        ReflectionTestUtils.setField(settings, "REFRESH_TOKEN_EXPIRATION_TIME", 120);
        ReflectionTestUtils.setField(settings, "TOKEN_ISSUER", "test");
        ReflectionTestUtils.setField(settings, "TOKEN_SIGNING_KEY", signingKey);
        return settings;
    }
}
