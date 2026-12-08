/* SwitchRecomp - Copyright 2026 MZ Labs
   Licensed under the GNU Affero General Public License v3.0, see LICENSE.txt and NOTICE.txt.
   Forks and derived works have to keep the credit to SwitchRecomp by MZ Labs and the startup screen. */
/* GL function pointer loading */
#define SWR_GL_NOMACROS
#include "glfn.h"
#include <stddef.h>
#include <string.h>
#if defined(__ANDROID__)
static void APIENTRY shim_glClearDepth(GLdouble d){ glClearDepthf((GLfloat)d); }
static void APIENTRY shim_glDrawBuffer(GLenum buf){
  if(buf==GL_NONE){ GLenum b=GL_NONE; glDrawBuffers(1,&b); }
  else { GLenum b=buf; glDrawBuffers(1,&b); }
}
static void APIENTRY shim_glPolygonMode(GLenum face, GLenum mode){ (void)face; (void)mode; }
static void APIENTRY shim_glLogicOp(GLenum op){ (void)op; }
static void APIENTRY shim_glProvokingVertex(GLenum mode){ (void)mode; }
static void APIENTRY shim_glPointSize(GLfloat sz){ (void)sz; }
static void APIENTRY shim_glViewportIndexedf(GLuint idx, GLfloat x, GLfloat y, GLfloat w, GLfloat h){ (void)idx; glViewport((GLint)x,(GLint)y,(GLsizei)w,(GLsizei)h); }
static void APIENTRY shim_glScissorIndexed(GLuint idx, GLint l, GLint b, GLsizei w, GLsizei h){ (void)idx; glScissor(l,b,w,h); }
static void APIENTRY shim_glDepthRangeIndexed(GLuint idx, GLdouble n, GLdouble f){ (void)idx; glDepthRangef((GLfloat)n,(GLfloat)f); }
static void APIENTRY shim_glEnablei(GLenum t, GLuint idx){ (void)idx; glEnable(t); }
static void APIENTRY shim_glDisablei(GLenum t, GLuint idx){ (void)idx; glDisable(t); }
static void APIENTRY shim_glColorMaski(GLuint idx, GLboolean r, GLboolean g, GLboolean b, GLboolean a){ (void)idx; glColorMask(r,g,b,a); }
static void APIENTRY shim_glBlendFuncSeparatei(GLuint buf, GLenum sr, GLenum dr, GLenum sa, GLenum da){ (void)buf; glBlendFuncSeparate(sr,dr,sa,da); }
static void APIENTRY shim_glBlendEquationSeparatei(GLuint buf, GLenum mr, GLenum ma){ (void)buf; glBlendEquationSeparate(mr,ma); }
static void APIENTRY shim_glDrawArraysInstancedBaseInstance(GLenum mode, GLint first, GLsizei count, GLsizei inst, GLuint base){ (void)base; glDrawArraysInstanced(mode,first,count,inst); }
static void APIENTRY shim_glDrawElementsInstancedBaseVertexBaseInstance(GLenum mode, GLsizei count, GLenum type, const void* idx, GLsizei inst, GLint bv, GLuint bi){ (void)bv; (void)bi; glDrawElementsInstanced(mode,count,type,idx,inst); }
static void APIENTRY shim_glGetBufferSubData(GLenum target, GLintptr off, GLsizeiptr sz, void* data){
  void* p=glMapBufferRange(target,off,sz,GL_MAP_READ_BIT);
  if(p){ memcpy(data,p,(size_t)sz); glUnmapBuffer(target); }
}
static void APIENTRY shim_glGetTexImage(GLenum target, GLint level, GLenum fmt, GLenum type, void* pixels){ (void)target; (void)level; (void)fmt; (void)type; (void)pixels; }
static void APIENTRY shim_glPrimitiveRestartIndex(GLuint idx){ (void)idx; }
static void APIENTRY shim_glFramebufferTexture(GLenum t, GLenum a, GLuint tex, GLint lvl){ glFramebufferTexture2D(t,a,GL_TEXTURE_2D,tex,lvl); }
#endif

#define X(T,n) T p_##n;
SWR_GL_FUNCS(X)
#undef X
PFNGLCLIPCONTROLPROC_ p_glClipControl;
PFNGLPROGRAMBINARYPROC p_glProgramBinary; PFNGLGETPROGRAMBINARYPROC p_glGetProgramBinary; PFNGLPROGRAMPARAMETERIPROC p_glProgramParameteri;
int swr_gl_load(void* (*gp)(const char*)){
  int ok=1;
#if defined(_WIN32)
  HMODULE gl=LoadLibraryA("opengl32.dll");
#define GETP(n) (gp(n)? gp(n) : (void*)GetProcAddress(gl,n))
#else
#define GETP(n) gp(n)
#endif
#define X(T,n) p_##n=(T)GETP(#n); if(!p_##n) ok=0;
  SWR_GL_FUNCS(X)
#undef X
  p_glClipControl=(PFNGLCLIPCONTROLPROC_)GETP("glClipControl");
  p_glProgramBinary=(PFNGLPROGRAMBINARYPROC)GETP("glProgramBinary"); p_glGetProgramBinary=(PFNGLGETPROGRAMBINARYPROC)GETP("glGetProgramBinary"); p_glProgramParameteri=(PFNGLPROGRAMPARAMETERIPROC)GETP("glProgramParameteri");
#if defined(__ANDROID__)
  if(!p_glClearDepth) p_glClearDepth=shim_glClearDepth;
  if(!p_glDrawBuffer) p_glDrawBuffer=shim_glDrawBuffer;
  if(!p_glPolygonMode) p_glPolygonMode=shim_glPolygonMode;
  if(!p_glLogicOp) p_glLogicOp=shim_glLogicOp;
  if(!p_glProvokingVertex) p_glProvokingVertex=shim_glProvokingVertex;
  if(!p_glPointSize) p_glPointSize=shim_glPointSize;
  if(!p_glViewportIndexedf) p_glViewportIndexedf=shim_glViewportIndexedf;
  if(!p_glScissorIndexed) p_glScissorIndexed=shim_glScissorIndexed;
  if(!p_glDepthRangeIndexed) p_glDepthRangeIndexed=shim_glDepthRangeIndexed;
  if(!p_glEnablei) p_glEnablei=shim_glEnablei;
  if(!p_glDisablei) p_glDisablei=shim_glDisablei;
  if(!p_glColorMaski) p_glColorMaski=shim_glColorMaski;
  if(!p_glBlendFuncSeparatei) p_glBlendFuncSeparatei=shim_glBlendFuncSeparatei;
  if(!p_glBlendEquationSeparatei) p_glBlendEquationSeparatei=shim_glBlendEquationSeparatei;
  if(!p_glDrawArraysInstancedBaseInstance) p_glDrawArraysInstancedBaseInstance=shim_glDrawArraysInstancedBaseInstance;
  if(!p_glDrawElementsInstancedBaseVertexBaseInstance) p_glDrawElementsInstancedBaseVertexBaseInstance=shim_glDrawElementsInstancedBaseVertexBaseInstance;
  if(!p_glGetBufferSubData) p_glGetBufferSubData=shim_glGetBufferSubData;
  if(!p_glGetTexImage) p_glGetTexImage=shim_glGetTexImage;
  if(!p_glPrimitiveRestartIndex) p_glPrimitiveRestartIndex=shim_glPrimitiveRestartIndex;
  if(!p_glFramebufferTexture) p_glFramebufferTexture=shim_glFramebufferTexture;
  if(!p_glClipControl) p_glClipControl=(PFNGLCLIPCONTROLPROC_)GETP("glClipControlEXT");
  ok = 1;
#endif
  return ok;
}
